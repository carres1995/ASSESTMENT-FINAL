-- Starting a direct conversation needs to resolve both participants' display
-- names server-side (the initiator's name isn't known client-side, only their
-- id from the JWT). app_user has zero direct grants on rw_users since V9, so
-- this is the same SECURITY DEFINER shape as rw_fn_login_lookup: a narrow,
-- single-purpose read of otherwise-inaccessible columns. It exposes the same
-- fields rw_sp_get_users already exposes to any authenticated user, so this
-- adds no new disclosure.
CREATE FUNCTION rw_fn_find_user_by_id(p_id UUID)
RETURNS TABLE(id UUID, email VARCHAR, full_name VARCHAR, "position" VARCHAR, created_at TIMESTAMPTZ)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    RETURN QUERY
    SELECT rw_users.id, rw_users.email, rw_users.full_name, rw_users."position", rw_users.created_at
    FROM rw_users
    WHERE rw_users.id = p_id AND rw_users.deleted_at IS NULL;
END;
$$;

GRANT EXECUTE ON FUNCTION rw_fn_find_user_by_id(UUID) TO app_user;
