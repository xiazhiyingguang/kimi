-- Preserve the original owner's permissive policies and optimize the new restrictive predicates.
drop policy if exists agent_social_owner_read on public.visit_cards;
drop policy if exists agent_social_owner_status on public.visit_cards;
alter policy agent_social_owner_read_limit on public.visit_cards
  using (owner_user_id = (select auth.uid())::text);
alter policy agent_social_owner_status_limit on public.visit_cards
  using (owner_user_id = (select auth.uid())::text)
  with check (owner_user_id = (select auth.uid())::text);
