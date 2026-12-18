-- NEXORA Migration 0004: Transactional RPC Functions, Cursor Pagination, Delta Sync & Realtime Authorization

-- 1. Atomic rate-limit helper (fixed search_path)
CREATE OR REPLACE FUNCTION public.consume_rate_limit(
    p_key TEXT,
    p_limit INTEGER,
    p_window_seconds INTEGER
)
RETURNS BOOLEAN
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_now TIMESTAMPTZ := NOW();
    v_count INTEGER;
    v_start TIMESTAMPTZ;
BEGIN
    SELECT count, window_start INTO v_count, v_start
    FROM public.rate_limits
    WHERE key = p_key
    FOR UPDATE;

    IF NOT FOUND OR EXTRACT(EPOCH FROM (v_now - v_start)) > p_window_seconds THEN
        INSERT INTO public.rate_limits (key, count, window_start)
        VALUES (p_key, 1, v_now)
        ON CONFLICT (key) DO UPDATE SET count = 1, window_start = v_now;
        RETURN TRUE;
    END IF;

    IF v_count >= p_limit THEN
        RETURN FALSE;
    END IF;

    UPDATE public.rate_limits SET count = count + 1 WHERE key = p_key;
    RETURN TRUE;
END;
$$;

-- 2. Idempotent transactional message send (member check + block check + rate limit + ON CONFLICT + receipt + conversation bump)
CREATE OR REPLACE FUNCTION public.send_message_idempotent(
    p_conversation_id UUID,
    p_client_uuid UUID,
    p_message_type TEXT,
    p_ciphertext TEXT,
    p_reply_to_message_id UUID DEFAULT NULL,
    p_expires_at TIMESTAMPTZ DEFAULT NULL
)
RETURNS SETOF public.messages
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_conv_type TEXT;
    v_peer_id UUID;
    v_inserted_id UUID;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF NOT public.is_conversation_member(p_conversation_id, v_uid) THEN
        RAISE EXCEPTION 'Unauthorized: user is not a member of conversation %', p_conversation_id;
    END IF;

    SELECT type INTO v_conv_type FROM public.conversations WHERE id = p_conversation_id;
    IF v_conv_type = 'direct' THEN
        SELECT user_id INTO v_peer_id
        FROM public.conversation_members
        WHERE conversation_id = p_conversation_id AND user_id <> v_uid
        LIMIT 1;
        IF v_peer_id IS NOT NULL AND public.is_blocked_between(v_uid, v_peer_id) THEN
            RAISE EXCEPTION 'Cannot send message: user is blocked';
        END IF;
    END IF;

    IF NOT public.consume_rate_limit('msg:' || v_uid::text, 60, 60) THEN
        RAISE EXCEPTION 'Rate limit exceeded for messaging';
    END IF;

    INSERT INTO public.messages (
        client_uuid, conversation_id, sender_id, message_type,
        ciphertext, reply_to_message_id, expires_at
    )
    VALUES (
        p_client_uuid, p_conversation_id, v_uid, COALESCE(p_message_type, 'text'),
        p_ciphertext, p_reply_to_message_id, p_expires_at
    )
    ON CONFLICT (sender_id, client_uuid) DO NOTHING
    RETURNING id INTO v_inserted_id;

    IF v_inserted_id IS NOT NULL THEN
        INSERT INTO public.message_receipts (message_id, user_id, status)
        VALUES (v_inserted_id, v_uid, 'sent')
        ON CONFLICT (message_id, user_id) DO NOTHING;

        UPDATE public.conversations SET updated_at = NOW() WHERE id = p_conversation_id;
    END IF;

    RETURN QUERY
    SELECT * FROM public.messages
    WHERE sender_id = v_uid AND client_uuid = p_client_uuid
    LIMIT 1;
END;
$$;

-- 3. Keyset / cursor-based pagination (strictly authorized to members)
CREATE OR REPLACE FUNCTION public.get_messages_cursor(
    p_conversation_id UUID,
    p_before_created_at TIMESTAMPTZ DEFAULT NULL,
    p_before_id UUID DEFAULT NULL,
    p_limit INTEGER DEFAULT 50
)
RETURNS SETOF public.messages
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_limit INTEGER := LEAST(GREATEST(COALESCE(p_limit, 50), 1), 100);
BEGIN
    IF v_uid IS NULL OR NOT public.is_conversation_member(p_conversation_id, v_uid) THEN
        RAISE EXCEPTION 'Unauthorized conversation access';
    END IF;

    RETURN QUERY
    SELECT * FROM public.messages m
    WHERE m.conversation_id = p_conversation_id
      AND (
          p_before_created_at IS NULL
          OR (m.created_at, m.id) < (p_before_created_at, COALESCE(p_before_id, 'ffffffff-ffff-ffff-ffff-ffffffffffff'::uuid))
      )
    ORDER BY m.created_at DESC, m.id DESC
    LIMIT v_limit;
END;
$$;

-- 4. Delta synchronization for missed/edited/soft-deleted messages upon reconnection
CREATE OR REPLACE FUNCTION public.sync_messages_since(
    p_conversation_id UUID,
    p_since TIMESTAMPTZ,
    p_limit INTEGER DEFAULT 200
)
RETURNS SETOF public.messages
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_limit INTEGER := LEAST(GREATEST(COALESCE(p_limit, 200), 1), 500);
BEGIN
    IF v_uid IS NULL OR NOT public.is_conversation_member(p_conversation_id, v_uid) THEN
        RAISE EXCEPTION 'Unauthorized conversation access';
    END IF;

    RETURN QUERY
    SELECT * FROM public.messages m
    WHERE m.conversation_id = p_conversation_id
      AND m.updated_at >= COALESCE(p_since, to_timestamp(0))
    ORDER BY m.updated_at ASC, m.created_at ASC
    LIMIT v_limit;
END;
$$;

-- 5. Atomic friend request acceptance + canonical friendship + deduplicated 1:1 direct conversation
CREATE OR REPLACE FUNCTION public.accept_friend_request_tx(p_request_id UUID)
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_sender UUID;
    v_receiver UUID;
    v_ua UUID;
    v_ub UUID;
    v_direct_key TEXT;
    v_conv_id UUID;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    SELECT sender_id, receiver_id INTO v_sender, v_receiver
    FROM public.friend_requests
    WHERE id = p_request_id AND receiver_id = v_uid AND status = 'pending'
    FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Pending friend request not found';
    END IF;

    IF public.is_blocked_between(v_sender, v_receiver) THEN
        RAISE EXCEPTION 'Cannot accept request while blocked';
    END IF;

    UPDATE public.friend_requests
    SET status = 'accepted', responded_at = NOW()
    WHERE id = p_request_id;

    v_ua := LEAST(v_sender, v_receiver);
    v_ub := GREATEST(v_sender, v_receiver);

    INSERT INTO public.friendships (user_a, user_b)
    VALUES (v_ua, v_ub)
    ON CONFLICT (user_a, user_b) DO NOTHING;

    v_direct_key := v_ua::text || ':' || v_ub::text;
    INSERT INTO public.conversations (type, direct_key, is_encrypted, created_by)
    VALUES ('direct', v_direct_key, TRUE, v_uid)
    ON CONFLICT (direct_key) DO UPDATE SET updated_at = NOW()
    RETURNING id INTO v_conv_id;

    INSERT INTO public.conversation_members (conversation_id, user_id, role)
    VALUES (v_conv_id, v_sender, 'member'), (v_conv_id, v_receiver, 'member')
    ON CONFLICT (conversation_id, user_id) DO NOTHING;

    INSERT INTO public.notifications (user_id, type, title, body, payload)
    VALUES (
        v_sender,
        'friend_accepted',
        'Friend Request Accepted',
        'You can now chat securely on NEXORA',
        jsonb_build_object('conversation_id', v_conv_id, 'friend_id', v_uid)
    );

    RETURN v_conv_id;
END;
$$;

-- 6. Atomic group or channel creation
CREATE OR REPLACE FUNCTION public.create_group_or_channel_tx(
    p_name TEXT,
    p_description TEXT DEFAULT '',
    p_is_channel BOOLEAN DEFAULT FALSE,
    p_is_public BOOLEAN DEFAULT FALSE
)
RETURNS UUID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_conv_id UUID;
    v_token TEXT := 'nx-' || replace(gen_random_uuid()::text, '-', '')::char(8);
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    INSERT INTO public.conversations (type, title, is_encrypted, created_by)
    VALUES (
        CASE WHEN p_is_channel THEN 'channel' ELSE 'group' END,
        trim(p_name),
        NOT COALESCE(p_is_public, FALSE),
        v_uid
    )
    RETURNING id INTO v_conv_id;

    INSERT INTO public.conversation_members (conversation_id, user_id, role)
    VALUES (v_conv_id, v_uid, 'owner');

    IF p_is_channel THEN
        INSERT INTO public.channels (id, name, description, is_public, invite_token, created_by)
        VALUES (v_conv_id, trim(p_name), trim(COALESCE(p_description, '')), COALESCE(p_is_public, FALSE), v_token, v_uid);

        INSERT INTO public.channel_members (channel_id, user_id, role)
        VALUES (v_conv_id, v_uid, 'owner');
    ELSE
        INSERT INTO public.groups (id, name, description, invite_token, created_by)
        VALUES (v_conv_id, trim(p_name), trim(COALESCE(p_description, '')), v_token, v_uid);

        INSERT INTO public.group_members (group_id, user_id, role, can_send_media, can_add_members)
        VALUES (v_conv_id, v_uid, 'owner', TRUE, TRUE);
    END IF;

    RETURN v_conv_id;
END;
$$;

REVOKE ALL ON FUNCTION public.consume_rate_limit(TEXT, INTEGER, INTEGER) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.send_message_idempotent(UUID, UUID, TEXT, TEXT, UUID, TIMESTAMPTZ) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.get_messages_cursor(UUID, TIMESTAMPTZ, UUID, INTEGER) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.sync_messages_since(UUID, TIMESTAMPTZ, INTEGER) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.accept_friend_request_tx(UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.create_group_or_channel_tx(TEXT, TEXT, BOOLEAN, BOOLEAN) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.send_message_idempotent(UUID, UUID, TEXT, TEXT, UUID, TIMESTAMPTZ) TO authenticated;
GRANT EXECUTE ON FUNCTION public.get_messages_cursor(UUID, TIMESTAMPTZ, UUID, INTEGER) TO authenticated;
GRANT EXECUTE ON FUNCTION public.sync_messages_since(UUID, TIMESTAMPTZ, INTEGER) TO authenticated;
GRANT EXECUTE ON FUNCTION public.accept_friend_request_tx(UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.create_group_or_channel_tx(TEXT, TEXT, BOOLEAN, BOOLEAN) TO authenticated;

-- Enable Supabase Realtime Publication & Broadcast/Presence Authorization
DO $$
BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.messages;
EXCEPTION WHEN duplicate_object OR undefined_object THEN NULL;
END $$;

DO $$
BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.message_receipts;
EXCEPTION WHEN duplicate_object OR undefined_object THEN NULL;
END $$;

DO $$
BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.friend_requests;
EXCEPTION WHEN duplicate_object OR undefined_object THEN NULL;
END $$;

DO $$
BEGIN
    ALTER PUBLICATION supabase_realtime ADD TABLE public.call_sessions;
EXCEPTION WHEN duplicate_object OR undefined_object THEN NULL;
END $$;

-- Private Realtime Broadcast/Presence authorization on realtime.messages (topic = "conv:<uuid>")
DO $$
BEGIN
    ALTER TABLE realtime.messages ENABLE ROW LEVEL SECURITY;

    DROP POLICY IF EXISTS nexora_realtime_conv_select ON realtime.messages;
    CREATE POLICY nexora_realtime_conv_select ON realtime.messages
        FOR SELECT TO authenticated
        USING (
            realtime.topic() ~ '^conv:[0-9a-fA-F-]{36}$'
            AND public.is_conversation_member((split_part(realtime.topic(), ':', 2))::uuid, auth.uid())
        );

    DROP POLICY IF EXISTS nexora_realtime_conv_insert ON realtime.messages;
    CREATE POLICY nexora_realtime_conv_insert ON realtime.messages
        FOR INSERT TO authenticated
        WITH CHECK (
            realtime.topic() ~ '^conv:[0-9a-fA-F-]{36}$'
            AND public.is_conversation_member((split_part(realtime.topic(), ':', 2))::uuid, auth.uid())
        );
EXCEPTION WHEN undefined_table OR insufficient_privilege OR undefined_function THEN
    NULL;
END $$;
