-- SYNCRONAG · Supabase · 05 · Tipo do aviso (urgente x dia a dia). Pode rodar de novo.
alter table public.avisos add column if not exists categoria text not null default 'andamento';
