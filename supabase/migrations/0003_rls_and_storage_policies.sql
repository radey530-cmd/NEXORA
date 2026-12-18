-- NEXORA Migration 0003: Non-Recursive Zero-Trust RLS & Storage Policies
-- Separate SELECT, INSERT, UPDATE, DELETE policies on every table; zero FOR ALL policies; zero privilege escalation.

ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.invite_codes ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.user_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.e2ee_key_bundles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.friend_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.friendships ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.blocked_users ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.conversation_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.groups ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.group_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channels ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.channel_members ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.message_receipts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.attachments ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.call_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.nearby_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.rate_limits ENABLE ROW LEVEL SECURITY;

-- Non-recursive SECURITY DEFINER helpers with locked search_path
CREATE OR REPLACE FUNCTION public.is_conversation_member(conv_id UUID, uid UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.conversation_members cm
        WHERE cm.conversation_id = conv_id AND cm.user_id = uid
    );
$$;

CREATE OR REPLACE FUNCTION public.is_conversation_admin(conv_id UUID, uid UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.conversation_members cm
        WHERE cm.conversation_id = conv_id AND cm.user_id = uid AND cm.role IN ('owner', 'admin')
    );
$$;

CREATE OR REPLACE FUNCTION public.is_group_admin(gid UUID, uid UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.group_members gm
        WHERE gm.group_id = gid AND gm.user_id = uid AND gm.role IN ('owner', 'admin')
    );
$$;

CREATE OR REPLACE FUNCTION public.is_channel_admin(cid UUID, uid UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.channel_members cm
        WHERE cm.channel_id = cid AND cm.user_id = uid AND cm.role IN ('owner', 'admin')
    );
$$;

CREATE OR REPLACE FUNCTION public.is_public_channel(cid UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.channels c
        WHERE c.id = cid AND c.is_public = TRUE
    );
$$;

CREATE OR REPLACE FUNCTION public.is_blocked_between(u1 UUID, u2 UUID)
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1 FROM public.blocked_users b
        WHERE (b.blocker_id = u1 AND b.blocked_id = u2)
           OR (b.blocker_id = u2 AND b.blocked_id = u1)
    );
$$;

REVOKE ALL ON FUNCTION public.is_conversation_member(UUID, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_conversation_admin(UUID, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_group_admin(UUID, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_channel_admin(UUID, UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_public_channel(UUID) FROM PUBLIC;
REVOKE ALL ON FUNCTION public.is_blocked_between(UUID, UUID) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION public.is_conversation_member(UUID, UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_conversation_admin(UUID, UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_group_admin(UUID, UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_channel_admin(UUID, UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_public_channel(UUID) TO authenticated;
GRANT EXECUTE ON FUNCTION public.is_blocked_between(UUID, UUID) TO authenticated;

-- 1. users (managed by auth.users trigger; owner read only)
CREATE POLICY users_select_own ON public.users FOR SELECT USING (auth.uid() = id);
CREATE POLICY users_insert_deny ON public.users FOR INSERT WITH CHECK (FALSE);
CREATE POLICY users_update_deny ON public.users FOR UPDATE USING (FALSE) WITH CHECK (FALSE);
CREATE POLICY users_delete_deny ON public.users FOR DELETE USING (FALSE);

-- 2. profiles
CREATE POLICY profiles_select_auth ON public.profiles
    FOR SELECT USING (auth.uid() IS NOT NULL AND NOT public.is_blocked_between(auth.uid(), id));
CREATE POLICY profiles_insert_own ON public.profiles
    FOR INSERT WITH CHECK (auth.uid() = id);
CREATE POLICY profiles_update_own ON public.profiles
    FOR UPDATE USING (auth.uid() = id) WITH CHECK (auth.uid() = id);
CREATE POLICY profiles_delete_own ON public.profiles
    FOR DELETE USING (auth.uid() = id);

-- 3. invite_codes
CREATE POLICY invite_codes_select_auth ON public.invite_codes
    FOR SELECT USING (auth.uid() = user_id OR (auth.uid() IS NOT NULL AND is_active = TRUE));
CREATE POLICY invite_codes_insert_own ON public.invite_codes
    FOR INSERT WITH CHECK (auth.uid() = user_id);
CREATE POLICY invite_codes_update_own ON public.invite_codes
    FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY invite_codes_delete_own ON public.invite_codes
    FOR DELETE USING (auth.uid() = user_id);

-- 4. user_devices
CREATE POLICY user_devices_select_own ON public.user_devices FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY user_devices_insert_own ON public.user_devices FOR INSERT WITH CHECK (auth.uid() = user_id);
CREATE POLICY user_devices_update_own ON public.user_devices FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY user_devices_delete_own ON public.user_devices FOR DELETE USING (auth.uid() = user_id);

-- 5. e2ee_key_bundles
CREATE POLICY e2ee_bundles_select_auth ON public.e2ee_key_bundles FOR SELECT USING (auth.uid() IS NOT NULL);
CREATE POLICY e2ee_bundles_insert_own ON public.e2ee_key_bundles FOR INSERT WITH CHECK (auth.uid() = user_id);
CREATE POLICY e2ee_bundles_update_own ON public.e2ee_key_bundles FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY e2ee_bundles_delete_own ON public.e2ee_key_bundles FOR DELETE USING (auth.uid() = user_id);

-- 6. friend_requests
CREATE POLICY friend_requests_select_participant ON public.friend_requests
    FOR SELECT USING (auth.uid() = sender_id OR auth.uid() = receiver_id);
CREATE POLICY friend_requests_insert_sender ON public.friend_requests
    FOR INSERT WITH CHECK (
        auth.uid() = sender_id
        AND status = 'pending'
        AND NOT public.is_blocked_between(sender_id, receiver_id)
    );
CREATE POLICY friend_requests_update_participant ON public.friend_requests
    FOR UPDATE USING (auth.uid() = sender_id OR auth.uid() = receiver_id)
    WITH CHECK (
        (auth.uid() = receiver_id AND status IN ('accepted', 'declined'))
        OR (auth.uid() = sender_id AND status = 'cancelled')
    );
CREATE POLICY friend_requests_delete_sender ON public.friend_requests
    FOR DELETE USING (auth.uid() = sender_id);

-- 7. friendships (created strictly via accept_friend_request_tx / service_role)
CREATE POLICY friendships_select_participant ON public.friendships
    FOR SELECT USING (auth.uid() = user_a OR auth.uid() = user_b);
CREATE POLICY friendships_insert_deny ON public.friendships
    FOR INSERT WITH CHECK (FALSE);
CREATE POLICY friendships_update_deny ON public.friendships
    FOR UPDATE USING (FALSE) WITH CHECK (FALSE);
CREATE POLICY friendships_delete_participant ON public.friendships
    FOR DELETE USING (auth.uid() = user_a OR auth.uid() = user_b);

-- 8. blocked_users
CREATE POLICY blocked_users_select_own ON public.blocked_users FOR SELECT USING (auth.uid() = blocker_id);
CREATE POLICY blocked_users_insert_own ON public.blocked_users FOR INSERT WITH CHECK (auth.uid() = blocker_id);
CREATE POLICY blocked_users_update_own ON public.blocked_users FOR UPDATE USING (auth.uid() = blocker_id) WITH CHECK (auth.uid() = blocker_id);
CREATE POLICY blocked_users_delete_own ON public.blocked_users FOR DELETE USING (auth.uid() = blocker_id);

-- 9. reports
CREATE POLICY reports_select_own ON public.reports FOR SELECT USING (auth.uid() = reporter_id);
CREATE POLICY reports_insert_own ON public.reports FOR INSERT WITH CHECK (auth.uid() = reporter_id AND status = 'open');
CREATE POLICY reports_update_deny ON public.reports FOR UPDATE USING (FALSE) WITH CHECK (FALSE);
CREATE POLICY reports_delete_deny ON public.reports FOR DELETE USING (FALSE);

-- 10. conversations
CREATE POLICY conversations_select_member ON public.conversations
    FOR SELECT USING (
        public.is_conversation_member(id, auth.uid())
        OR public.is_public_channel(id)
    );
CREATE POLICY conversations_insert_creator ON public.conversations
    FOR INSERT WITH CHECK (auth.uid() = created_by);
CREATE POLICY conversations_update_admin ON public.conversations
    FOR UPDATE USING (public.is_conversation_admin(id, auth.uid()))
    WITH CHECK (public.is_conversation_admin(id, auth.uid()));
CREATE POLICY conversations_delete_admin ON public.conversations
    FOR DELETE USING (public.is_conversation_admin(id, auth.uid()));

-- 11. conversation_members (non-recursive + anti-escalation)
CREATE POLICY conv_members_select_member ON public.conversation_members
    FOR SELECT USING (public.is_conversation_member(conversation_id, auth.uid()));
CREATE POLICY conv_members_insert_authorized ON public.conversation_members
    FOR INSERT WITH CHECK (
        public.is_conversation_admin(conversation_id, auth.uid())
        OR (
            auth.uid() = user_id
            AND role = 'subscriber'
            AND public.is_public_channel(conversation_id)
        )
        OR (
            auth.uid() = user_id
            AND role = 'owner'
            AND EXISTS (
                SELECT 1 FROM public.conversations c
                WHERE c.id = conversation_id AND c.created_by = auth.uid()
            )
        )
    );
CREATE POLICY conv_members_update_authorized ON public.conversation_members
    FOR UPDATE USING (
        auth.uid() = user_id OR public.is_conversation_admin(conversation_id, auth.uid())
    )
    WITH CHECK (
        public.is_conversation_admin(conversation_id, auth.uid())
        OR (auth.uid() = user_id AND role = 'member')
    );
CREATE POLICY conv_members_delete_authorized ON public.conversation_members
    FOR DELETE USING (
        auth.uid() = user_id OR public.is_conversation_admin(conversation_id, auth.uid())
    );

-- 12. groups
CREATE POLICY groups_select_member ON public.groups
    FOR SELECT USING (public.is_conversation_member(id, auth.uid()));
CREATE POLICY groups_insert_creator ON public.groups
    FOR INSERT WITH CHECK (auth.uid() = created_by);
CREATE POLICY groups_update_admin ON public.groups
    FOR UPDATE USING (public.is_group_admin(id, auth.uid()))
    WITH CHECK (public.is_group_admin(id, auth.uid()));
CREATE POLICY groups_delete_admin ON public.groups
    FOR DELETE USING (public.is_group_admin(id, auth.uid()));

-- 13. group_members (non-recursive + anti-escalation)
CREATE POLICY group_members_select_member ON public.group_members
    FOR SELECT USING (public.is_conversation_member(group_id, auth.uid()));
CREATE POLICY group_members_insert_admin ON public.group_members
    FOR INSERT WITH CHECK (
        public.is_group_admin(group_id, auth.uid())
        OR (
            auth.uid() = user_id
            AND role = 'owner'
            AND EXISTS (SELECT 1 FROM public.groups g WHERE g.id = group_id AND g.created_by = auth.uid())
        )
    );
CREATE POLICY group_members_update_admin ON public.group_members
    FOR UPDATE USING (public.is_group_admin(group_id, auth.uid()))
    WITH CHECK (public.is_group_admin(group_id, auth.uid()));
CREATE POLICY group_members_delete_self_or_admin ON public.group_members
    FOR DELETE USING (auth.uid() = user_id OR public.is_group_admin(group_id, auth.uid()));

-- 14. channels
CREATE POLICY channels_select_visible ON public.channels
    FOR SELECT USING (is_public = TRUE OR public.is_conversation_member(id, auth.uid()));
CREATE POLICY channels_insert_creator ON public.channels
    FOR INSERT WITH CHECK (auth.uid() = created_by);
CREATE POLICY channels_update_admin ON public.channels
    FOR UPDATE USING (public.is_channel_admin(id, auth.uid()))
    WITH CHECK (public.is_channel_admin(id, auth.uid()));
CREATE POLICY channels_delete_admin ON public.channels
    FOR DELETE USING (public.is_channel_admin(id, auth.uid()));

-- 15. channel_members (non-recursive + anti-escalation)
CREATE POLICY channel_members_select_member ON public.channel_members
    FOR SELECT USING (public.is_conversation_member(channel_id, auth.uid()));
CREATE POLICY channel_members_insert_authorized ON public.channel_members
    FOR INSERT WITH CHECK (
        public.is_channel_admin(channel_id, auth.uid())
        OR (auth.uid() = user_id AND role = 'subscriber' AND public.is_public_channel(channel_id))
        OR (
            auth.uid() = user_id
            AND role = 'owner'
            AND EXISTS (SELECT 1 FROM public.channels c WHERE c.id = channel_id AND c.created_by = auth.uid())
        )
    );
CREATE POLICY channel_members_update_admin ON public.channel_members
    FOR UPDATE USING (public.is_channel_admin(channel_id, auth.uid()))
    WITH CHECK (public.is_channel_admin(channel_id, auth.uid()));
CREATE POLICY channel_members_delete_self_or_admin ON public.channel_members
    FOR DELETE USING (auth.uid() = user_id OR public.is_channel_admin(channel_id, auth.uid()));

-- 16. messages (strict membership, zero cross-user leakage, soft-delete enforced)
CREATE POLICY messages_select_member ON public.messages
    FOR SELECT USING (public.is_conversation_member(conversation_id, auth.uid()));
CREATE POLICY messages_insert_member ON public.messages
    FOR INSERT WITH CHECK (
        auth.uid() = sender_id AND public.is_conversation_member(conversation_id, auth.uid())
    );
CREATE POLICY messages_update_sender_or_admin ON public.messages
    FOR UPDATE USING (
        public.is_conversation_member(conversation_id, auth.uid())
        AND (auth.uid() = sender_id OR public.is_conversation_admin(conversation_id, auth.uid()))
    )
    WITH CHECK (
        public.is_conversation_member(conversation_id, auth.uid())
        AND (auth.uid() = sender_id OR public.is_conversation_admin(conversation_id, auth.uid()))
    );
CREATE POLICY messages_delete_deny_hard ON public.messages
    FOR DELETE USING (FALSE);

-- 17. message_receipts
CREATE POLICY receipts_select_member ON public.message_receipts
    FOR SELECT USING (
        EXISTS (
            SELECT 1 FROM public.messages m
            WHERE m.id = message_id AND public.is_conversation_member(m.conversation_id, auth.uid())
        )
    );
CREATE POLICY receipts_insert_own ON public.message_receipts
    FOR INSERT WITH CHECK (
        auth.uid() = user_id
        AND EXISTS (
            SELECT 1 FROM public.messages m
            WHERE m.id = message_id AND public.is_conversation_member(m.conversation_id, auth.uid())
        )
    );
CREATE POLICY receipts_update_own ON public.message_receipts
    FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY receipts_delete_own ON public.message_receipts
    FOR DELETE USING (auth.uid() = user_id);

-- 18. attachments
CREATE POLICY attachments_select_member ON public.attachments
    FOR SELECT USING (public.is_conversation_member(conversation_id, auth.uid()));
CREATE POLICY attachments_insert_member ON public.attachments
    FOR INSERT WITH CHECK (
        auth.uid() = uploader_id AND public.is_conversation_member(conversation_id, auth.uid())
    );
CREATE POLICY attachments_update_deny ON public.attachments
    FOR UPDATE USING (FALSE) WITH CHECK (FALSE);
CREATE POLICY attachments_delete_uploader ON public.attachments
    FOR DELETE USING (auth.uid() = uploader_id AND public.is_conversation_member(conversation_id, auth.uid()));

-- 19. notifications
CREATE POLICY notifications_select_own ON public.notifications FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY notifications_insert_deny ON public.notifications FOR INSERT WITH CHECK (FALSE);
CREATE POLICY notifications_update_own ON public.notifications FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY notifications_delete_own ON public.notifications FOR DELETE USING (auth.uid() = user_id);

-- 20. call_sessions
CREATE POLICY call_sessions_select_participant ON public.call_sessions
    FOR SELECT USING (auth.uid() = caller_id OR auth.uid() = callee_id);
CREATE POLICY call_sessions_insert_caller ON public.call_sessions
    FOR INSERT WITH CHECK (auth.uid() = caller_id AND NOT public.is_blocked_between(caller_id, callee_id));
CREATE POLICY call_sessions_update_participant ON public.call_sessions
    FOR UPDATE USING (auth.uid() = caller_id OR auth.uid() = callee_id)
    WITH CHECK (auth.uid() = caller_id OR auth.uid() = callee_id);
CREATE POLICY call_sessions_delete_deny ON public.call_sessions
    FOR DELETE USING (FALSE);

-- 21. nearby_sessions
CREATE POLICY nearby_sessions_select_own ON public.nearby_sessions FOR SELECT USING (auth.uid() = user_id);
CREATE POLICY nearby_sessions_insert_own ON public.nearby_sessions FOR INSERT WITH CHECK (auth.uid() = user_id);
CREATE POLICY nearby_sessions_update_own ON public.nearby_sessions FOR UPDATE USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
CREATE POLICY nearby_sessions_delete_own ON public.nearby_sessions FOR DELETE USING (auth.uid() = user_id);

-- 22. rate_limits (zero client access)
CREATE POLICY rate_limits_select_deny ON public.rate_limits FOR SELECT USING (FALSE);
CREATE POLICY rate_limits_insert_deny ON public.rate_limits FOR INSERT WITH CHECK (FALSE);
CREATE POLICY rate_limits_update_deny ON public.rate_limits FOR UPDATE USING (FALSE) WITH CHECK (FALSE);
CREATE POLICY rate_limits_delete_deny ON public.rate_limits FOR DELETE USING (FALSE);

-- Storage RLS for private bucket nexora-media ("<conversation_uuid>/<file_uuid>.nxe")
CREATE POLICY storage_nexora_media_select ON storage.objects
    FOR SELECT USING (
        bucket_id = 'nexora-media'
        AND auth.uid() IS NOT NULL
        AND split_part(name, '/', 1) ~* '^[0-9a-f-]{36}$'
        AND public.is_conversation_member((split_part(name, '/', 1))::uuid, auth.uid())
    );
CREATE POLICY storage_nexora_media_insert ON storage.objects
    FOR INSERT WITH CHECK (
        bucket_id = 'nexora-media'
        AND auth.uid() IS NOT NULL
        AND split_part(name, '/', 1) ~* '^[0-9a-f-]{36}$'
        AND public.is_conversation_member((split_part(name, '/', 1))::uuid, auth.uid())
    );
CREATE POLICY storage_nexora_media_update ON storage.objects
    FOR UPDATE USING (
        bucket_id = 'nexora-media'
        AND auth.uid() = owner
    ) WITH CHECK (
        bucket_id = 'nexora-media'
        AND auth.uid() = owner
    );
CREATE POLICY storage_nexora_media_delete ON storage.objects
    FOR DELETE USING (
        bucket_id = 'nexora-media'
        AND auth.uid() = owner
    );
