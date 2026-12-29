-- Organic Pet Visits: persistent pet encounter memory + semantic taste summary ready for pgvector
CREATE TABLE IF NOT EXISTS public.pet_encounters (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_user_id text NOT NULL,
    peer_user_id text NOT NULL,
    peer_pet_name text NOT NULL DEFAULT '',
    encounter_count integer NOT NULL DEFAULT 1,
    last_vibe text NOT NULL DEFAULT 'curious',
    last_spot text NOT NULL DEFAULT '',
    last_summary text NOT NULL DEFAULT '',
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (owner_user_id, peer_user_id)
);

CREATE INDEX IF NOT EXISTS idx_pet_encounters_owner_updated
    ON public.pet_encounters (owner_user_id, updated_at DESC);

ALTER TABLE public.pet_encounters ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "pet_encounters_owner_select" ON public.pet_encounters;
CREATE POLICY "pet_encounters_owner_select"
    ON public.pet_encounters
    FOR SELECT
    TO authenticated
    USING ((select auth.uid())::text = owner_user_id);

DROP POLICY IF EXISTS "pet_encounters_owner_insert" ON public.pet_encounters;
CREATE POLICY "pet_encounters_owner_insert"
    ON public.pet_encounters
    FOR INSERT
    TO authenticated
    WITH CHECK ((select auth.uid())::text = owner_user_id);

DROP POLICY IF EXISTS "pet_encounters_owner_update" ON public.pet_encounters;
CREATE POLICY "pet_encounters_owner_update"
    ON public.pet_encounters
    FOR UPDATE
    TO authenticated
    USING ((select auth.uid())::text = owner_user_id)
    WITH CHECK ((select auth.uid())::text = owner_user_id);

DROP POLICY IF EXISTS "pet_encounters_owner_delete" ON public.pet_encounters;
CREATE POLICY "pet_encounters_owner_delete"
    ON public.pet_encounters
    FOR DELETE
    TO authenticated
    USING ((select auth.uid())::text = owner_user_id);
