-- SYNCRONAG · Supabase · 04 · Plugin "Acompanhamento do cliente"
-- O cliente abre o link da OS (sem login) e vê só o andamento.
-- O link é um código aleatório de 128 bits guardado na própria OS (dados.acompanhamento).
-- Mostra apenas: empresa, nº da OS, equipamento, frota/SN, unidade, etapas e datas.
-- NÃO mostra: telefone, CPF, preços, observações internas, nomes dos técnicos.
-- Expira 30 dias depois da entrega. Só funciona com o plugin ligado e a empresa ativa. Pode rodar de novo.

create index if not exists ordens_acompanhamento on public.ordens ((dados ->> 'acompanhamento'));

create or replace function public.acompanhar(t text) returns json
language plpgsql stable security definer set search_path = public as $$
declare o record; e record; entregue_em bigint;
begin
  if t is null or length(t) < 32 then return null; end if;
  select * into o from public.ordens where dados ->> 'acompanhamento' = t limit 1;
  if o is null then return null; end if;
  select * into e from public.empresas where codigo = o.empresa;
  if e is null or not e.ativa or e.excluida then return null; end if;
  if not exists (select 1 from public.plugins p where p.empresa = o.empresa and p.plugin = 'acompanhamento' and p.status = 'Ativo') then
    return null;
  end if;
  entregue_em := nullif(o.dados -> 'entrega' ->> 'em', '')::bigint;
  if entregue_em is not null and entregue_em < (extract(epoch from now()) * 1000)::bigint - 30::bigint * 86400000 then
    return json_build_object('expirado', true, 'empresa', e.nome);
  end if;
  return json_build_object(
    'empresa', e.nome,
    'numero', o.numero,
    'equipamento', o.dados ->> 'aeronave',
    'serie', o.dados ->> 'serie',
    'unidade', o.dados ->> 'unidadeNome',
    'entrada', (o.dados ->> 'data')::bigint,
    'status', o.status,
    'entregue_em', entregue_em,
    'etapas', coalesce((select json_agg(json_build_object('status', h ->> 'status', 'em', (h ->> 'em')::bigint))
                        from json_array_elements((o.dados -> 'historico')::json) h), '[]'::json)
  );
end $$;

revoke all on function public.acompanhar(text) from public;
grant execute on function public.acompanhar(text) to anon, authenticated;
