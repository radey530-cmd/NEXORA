-- NEXORA Performance Indexes, Partial Unique Constraints & Triggers
-- Synced with supabase/migrations/0002_indexes_and_triggers.sql

CREATE INDEX IF NOT EXISTS idx_profiles_username ON public.profiles (lower(username));
CREATE INDEX IF NOT EXISTS idx_invite_codes_active_code ON public.invite_codes (code) WHERE is_active = TRUE;
CREATE UNIQUE INDEX IF NOT EXISTS idx_invite_codes_one_active_per_user ON public.invite_codes (user_id) WHERE is_active = TRUE;
CREATE INDEX IF NOT EXISTS idx_invite_codes_user_id ON public.invite_codes (user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_friend_requests_receiver_pending ON public.friend_requests (receiver_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_friend_requests_sender_created ON public.friend_requests (sender_id, created_at DESC);
CREATE UNIQUE INDEX IF NOT EXISTS idx_friend_requests_unique_pending ON public.friend_requests (sender_id, receiver_id) WHERE status = 'pending';

CREATE INDEX IF NOT EXISTS idx_friendships_user_a ON public.friendships (user_a);
CREATE INDEX IF NOT EXISTS idx_friendships_user_b ON public.friendships (user_b);

CREATE INDEX IF NOT EXISTS idx_conversation_members_user ON public.conversation_members (user_id, conversation_id);
CREATE INDEX IF NOT EXISTS idx_messages_cursor ON public.messages (conversation_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_messages_sync_updated ON public.messages (conversation_id, updated_at ASC);
CREATE INDEX IF NOT EXISTS idx_messages_client_uuid ON public.messages (client_uuid);
CREATE INDEX IF NOT EXISTS idx_message_receipts_msg ON public.message_receipts (message_id, user_id);

CREATE INDEX IF NOT EXISTS idx_attachments_message ON public.attachments (message_id);
CREATE INDEX IF NOT EXISTS idx_attachments_conversation ON public.attachments (conversation_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_devices_user ON public.user_devices (user_id) WHERE is_revoked = FALSE;
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread ON public.notifications (user_id, is_read, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_call_sessions_callee_status ON public.call_sessions (callee_id, status, started_at DESC);
CREATE INDEX IF NOT EXISTS idx_channels_public ON public.channels (is_public) WHERE is_public = TRUE;

CREATE OR REPLACE FUNCTION public.touch_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public
AS $$
BEGIN
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_users_updated_at ON public.users;
CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON public.users FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

DROP TRIGGER IF EXISTS trg_profiles_updated_at ON public.profiles;
CREATE TRIGGER trg_profiles_updated_at BEFORE UPDATE ON public.profiles FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

DROP TRIGGER IF EXISTS trg_conversations_updated_at ON public.conversations;
CREATE TRIGGER trg_conversations_updated_at BEFORE UPDATE ON public.conversations FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

DROP TRIGGER IF EXISTS trg_receipts_updated_at ON public.message_receipts;
CREATE TRIGGER trg_receipts_updated_at BEFORE UPDATE ON public.message_receipts FOR EACH ROW EXECUTE FUNCTION public.touch_updated_at();

CREATE OR REPLACE FUNCTION public.guard_message_update()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    actor UUID := auth.uid();
BEGIN
    IF NEW.id <> OLD.id
       OR NEW.client_uuid <> OLD.client_uuid
       OR NEW.conversation_id <> OLD.conversation_id
       OR NEW.sender_id <> OLD.sender_id
       OR NEW.created_at <> OLD.created_at THEN
        RAISE EXCEPTION 'Immutable message identity fields cannot be modified';
    END IF;

    IF actor IS NOT NULL AND actor <> OLD.sender_id THEN
        IF (NEW.ciphertext IS DISTINCT FROM OLD.ciphertext AND NOT NEW.deleted_for_everyone)
           OR NEW.is_edited IS DISTINCT FROM OLD.is_edited THEN
            RAISE EXCEPTION 'Only the sender can edit message content';
        END IF;
    END IF;

    IF NEW.deleted_for_everyone = TRUE AND OLD.deleted_for_everyone = FALSE THEN
        NEW.deleted_at := NOW();
        NEW.deleted_by := COALESCE(actor, NEW.deleted_by);
        NEW.ciphertext := '';
    END IF;

    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_messages_guard_update ON public.messages;
CREATE TRIGGER trg_messages_guard_update
    BEFORE UPDATE ON public.messages
    FOR EACH ROW EXECUTE FUNCTION public.guard_message_update();
