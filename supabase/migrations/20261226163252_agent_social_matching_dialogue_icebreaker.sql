-- Persist explainable visit results and a shared, privacy-safe direct-chat icebreaker.
alter table public.visit_cards
  add column if not exists match_dimensions jsonb not null default '[]'::jsonb,
  add column if not exists dialogue jsonb not null default '[]'::jsonb,
  add column if not exists recommendation text not null default '',
  add column if not exists intent text not null default '',
  add column if not exists bound_plan_id text,
  add column if not exists visitor_nickname text not null default '',
  add column if not exists visitor_pet_name text not null default '',
  add column if not exists target_avatar_url text not null default '',
  add column if not exists spot_post_id text;

alter table public.chat_conversations
  add column if not exists icebreaker jsonb;

create index if not exists visit_cards_target_created_idx on public.visit_cards (target_user_id, created_at desc);


-- Visit scores and dialogue are service-owned. Authenticated clients may read and
-- update the status of their own cards; incoming visits go through the redacted Edge action.
alter table public.visit_cards enable row level security;
revoke all on public.visit_cards from public, anon, authenticated;
grant select, update(status) on public.visit_cards to authenticated;

drop policy if exists agent_social_owner_read on public.visit_cards;
create policy agent_social_owner_read on public.visit_cards
  for select to authenticated using (owner_user_id::text = auth.uid()::text);
drop policy if exists agent_social_owner_read_limit on public.visit_cards;
create policy agent_social_owner_read_limit on public.visit_cards as restrictive
  for select to authenticated using (owner_user_id::text = auth.uid()::text);

drop policy if exists agent_social_owner_status on public.visit_cards;
create policy agent_social_owner_status on public.visit_cards
  for update to authenticated using (owner_user_id::text = auth.uid()::text)
  with check (owner_user_id::text = auth.uid()::text);
drop policy if exists agent_social_owner_status_limit on public.visit_cards;
create policy agent_social_owner_status_limit on public.visit_cards as restrictive
  for update to authenticated using (owner_user_id::text = auth.uid()::text)
  with check (owner_user_id::text = auth.uid()::text);
