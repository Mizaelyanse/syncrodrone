-- Auditoria com selo de garantia SYNCRONAG
-- O suporte exporta a auditoria de um cliente; o servidor calcula a impressão digital (SHA-256)
-- dos registros e guarda com um código. Qualquer pessoa confere o código na página pública
-- /verificar: o servidor recalcula e diz se os registros continuam idênticos.

-- 1) Nenhum registro de auditoria é alterado, nem por quem tem acesso direto ao banco
create or replace function public.auditoria_sem_edicao() returns trigger
language plpgsql as $$
begin
  raise exception 'Registros de auditoria não podem ser alterados.';
end $$;
drop trigger if exists auditoria_sem_edicao on public.auditoria;
create trigger auditoria_sem_edicao before update on public.auditoria
  for each row execute function public.auditoria_sem_edicao();

-- 2) Selos emitidos (só leitura pelas funções abaixo)
create table if not exists public.auditoria_selos (
  codigo        text primary key,
  empresa       text not null references public.empresas(codigo) on delete cascade,
  empresa_nome  text not null,
  de            bigint not null,
  ate           bigint not null,
  qtd           integer not null,
  hash          text not null,
  gerado_em     bigint not null,
  gerado_por    text not null
);
alter table public.auditoria_selos enable row level security;
revoke all on public.auditoria_selos from public, anon, authenticated;

-- Texto canônico dos registros (a mesma regra na emissão e na conferência)
create or replace function public.auditoria_canonica(p_empresa text, p_de bigint, p_ate bigint)
returns table (qtd integer, hash text)
language sql stable security definer set search_path = public as $$
  select count(*)::integer,
         encode(sha256(convert_to(coalesce(string_agg(
           concat_ws('|', a.id::text, a.em::text, coalesce(a.por_nome, ''), coalesce(a.papel, ''), coalesce(a.os, 0)::text, coalesce(a.acao, '')),
           E'\n' order by a.em, a.id), ''), 'UTF8')), 'hex')
  from public.auditoria a
  where a.empresa = p_empresa and a.em between p_de and p_ate
$$;
revoke all on function public.auditoria_canonica(text, bigint, bigint) from public, anon, authenticated;

-- Emissão: só o suporte SYNCRONAG
create or replace function public.selar_auditoria(p_empresa text, p_de bigint, p_ate bigint)
returns json language plpgsql security definer set search_path = public as $$
declare c record; v_codigo text; v_nome text; v_por text; v_agora bigint := (extract(epoch from now()) * 1000)::bigint;
  v_fim bigint; -- até 1 ms antes de agora: o próprio registro da emissão fica fora do selo
begin
  if not sou_suporte() then raise exception 'Só o suporte SYNCRONAG emite auditoria com selo.'; end if;
  select nome into v_nome from empresas where codigo = p_empresa;
  if v_nome is null then raise exception 'Empresa não encontrada.'; end if;
  if p_de > p_ate then raise exception 'A data inicial é depois da final.'; end if;
  v_fim := least(p_ate, v_agora - 1);
  select * into c from auditoria_canonica(p_empresa, p_de, v_fim);
  if c.qtd = 0 then raise exception 'Nenhum registro de auditoria nesse período.'; end if;
  select nome into v_por from perfis where id = auth.uid();
  v_codigo := upper(regexp_replace(substr(replace(gen_random_uuid()::text, '-', ''), 1, 12), '(.{4})(.{4})(.{4})', '\1-\2-\3'));
  insert into auditoria_selos values (v_codigo, p_empresa, v_nome, p_de, v_fim, c.qtd, c.hash, v_agora, coalesce(v_por, 'Suporte SYNCRONAG'));
  insert into auditoria (empresa, acao) values (p_empresa, 'Suporte emitiu a auditoria com selo ' || v_codigo || ' (' || c.qtd || ' registros)');
  return json_build_object('codigo', v_codigo, 'hash', c.hash, 'qtd', c.qtd, 'gerado_em', v_agora, 'de', p_de, 'ate', v_fim);
end $$;
revoke all on function public.selar_auditoria(text, bigint, bigint) from public, anon;
grant execute on function public.selar_auditoria(text, bigint, bigint) to authenticated;

-- Conferência pública: não mostra nenhum registro, só se o selo existe e se continua íntegro
create or replace function public.verificar_selo(p_codigo text)
returns json language plpgsql stable security definer set search_path = public as $$
declare s record; c record;
begin
  select * into s from auditoria_selos where codigo = upper(trim(p_codigo));
  if s is null then return null; end if;
  select * into c from auditoria_canonica(s.empresa, s.de, s.ate);
  return json_build_object('empresa', s.empresa_nome, 'de', s.de, 'ate', s.ate, 'qtd', s.qtd, 'hash', s.hash,
    'gerado_em', s.gerado_em, 'gerado_por', s.gerado_por, 'integro', c.hash = s.hash and c.qtd = s.qtd, 'qtd_atual', c.qtd);
end $$;
revoke all on function public.verificar_selo(text) from public;
grant execute on function public.verificar_selo(text) to anon, authenticated;
