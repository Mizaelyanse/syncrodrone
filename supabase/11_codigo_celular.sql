-- SYNCRONAG · código no celular (aplicativo autenticador) para o SUPORTE. Rodar depois do 10.
-- Quem ativou só tem acesso depois do código: a sessão passa de aal1 para aal2.
-- Quem não ativou (todos os clientes) continua igual: a regra nova não muda nada para eles.
begin;

create or replace function public.falta_codigo() returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce(auth.jwt() ->> 'aal', 'aal1') <> 'aal2'
    and exists (select 1 from auth.mfa_factors f where f.user_id = auth.uid() and f.status = 'verified')
$$;
revoke execute on function public.falta_codigo() from public, anon;
grant execute on function public.falta_codigo() to authenticated;

create or replace function public.minha_empresa() returns text
language sql stable security definer set search_path = public as $$
  select p.empresa from public.perfis p join public.empresas e on e.codigo = p.empresa
  where p.id = auth.uid() and p.ativo and not p.excluido and not p.travado and e.ativa and not e.excluida and not public.falta_codigo()
$$;

create or replace function public.meu_papel() returns text
language sql stable security definer set search_path = public as $$
  select p.papel from public.perfis p join public.empresas e on e.codigo = p.empresa
  where p.id = auth.uid() and p.ativo and not p.excluido and not p.travado and e.ativa and not e.excluida and not public.falta_codigo()
$$;

-- Códigos reserva: só o resumo (SHA-256) fica guardado, e cada um vale uma vez
create table if not exists public.codigos_reserva (
  usuario uuid not null references auth.users (id) on delete cascade,
  resumo text not null,
  primary key (usuario, resumo)
);
alter table public.codigos_reserva enable row level security;
revoke all on public.codigos_reserva from anon, authenticated;
grant select, insert, delete on public.codigos_reserva to service_role;

commit;
