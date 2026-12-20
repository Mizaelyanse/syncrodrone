-- SYNCRONAG · Supabase · 02 · Ajuste: o ADM ainda registra pagamento em OS já entregue
-- (o técnico continua sem poder alterar OS entregue). Pode rodar de novo.
drop policy if exists ordens_alterar on public.ordens;
create policy ordens_alterar on public.ordens for update to authenticated
  using (public.da_minha_empresa(empresa) and (status <> 'Entregue' or public.sou_adm()))
  with check (public.da_minha_empresa(empresa));
