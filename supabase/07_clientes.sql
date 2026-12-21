-- SYNCRONAG · Supabase · 07 · Plugin Clientes e frota. Pode rodar de novo.
-- Uma linha por cliente; a frota (equipamentos) vai junto no JSON "dados".
-- Todos da empresa cadastram e corrigem (o técnico cadastra no balcão); nada é apagado.

create table if not exists public.clientes (
  id          uuid primary key,
  empresa     text not null references public.empresas(codigo),
  nome        text not null,
  dados       jsonb not null,
  alterado_em timestamptz not null default now()
);
create index if not exists clientes_empresa on public.clientes (empresa);
create index if not exists clientes_alterado_em on public.clientes (alterado_em);
drop trigger if exists marca_alteracao on public.clientes;
create trigger marca_alteracao before update on public.clientes for each row execute function public.marca_alteracao();

alter table public.clientes enable row level security;
drop policy if exists clientes_ver on public.clientes;
create policy clientes_ver on public.clientes for select to authenticated
  using (public.da_minha_empresa(empresa) or public.sou_suporte());
drop policy if exists clientes_criar on public.clientes;
create policy clientes_criar on public.clientes for insert to authenticated
  with check (public.da_minha_empresa(empresa));
drop policy if exists clientes_alterar on public.clientes;
create policy clientes_alterar on public.clientes for update to authenticated
  using (public.da_minha_empresa(empresa)) with check (public.da_minha_empresa(empresa));

revoke all on public.clientes from anon;
grant select, insert, update on public.clientes to authenticated;
grant all on public.clientes to service_role;
