package com.syncronag.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientesTest {
    private fun cenarioComPlugin() = Cenario().also { it.servidor.definirStatusPlugin("oficinaa", PLUGIN_CLIENTES, StatusPlugin.Ativo) }

    @Test fun `sem o plugin nao cadastra cliente`() {
        val c = Cenario()
        assertThrows(ErroServidor::class.java) { c.servidor.salvarClienteOficina(c.adm, Cliente("", "Fazenda X")) }
        // e a OS não cria cadastro escondido
        c.servidor.salvarOrdem(c.tec, c.novaOs())
        assertTrue(c.servidor.clientes(c.adm).isEmpty())
    }

    @Test fun `OS registrada cadastra cliente e equipamento sozinha e reaproveita depois`() {
        val c = cenarioComPlugin()
        c.servidor.salvarOrdem(c.tec, c.novaOs(serie = "SN-1"))
        val cl = c.servidor.clientes(c.adm).single()
        assertEquals("Fazenda X", cl.nome)
        assertEquals("16999990000", cl.telefone)
        assertEquals(listOf("SN-1"), cl.frota.map { it.serie })
        // Segunda OS do mesmo cliente com outro equipamento: mesmo cadastro, frota cresce
        c.servidor.salvarOrdem(c.tec, c.novaOs(serie = "SN-2"))
        val de = c.servidor.clientes(c.adm).single()
        assertEquals(setOf("SN-1", "SN-2"), de.frota.map { it.serie }.toSet())
        assertEquals("Fazenda X", c.servidor.clienteDaSerie(c.tec, "sn-2")!!.first.nome)
        assertEquals(2, c.servidor.ordensDoCliente(c.adm, de).size)
    }

    @Test fun `valida documento, nome e frota repetida`() {
        val c = cenarioComPlugin()
        val s = c.adm
        assertThrows(ErroServidor::class.java) { c.servidor.salvarClienteOficina(s, Cliente("", "Joao", documento = "123.456.789-00")) }
        val a = c.servidor.salvarClienteOficina(s, Cliente("", "João Silva", documento = "529.982.247-25", telefone = "(19) 99999-0000"))
        assertEquals("529.982.247-25", a.documento)
        assertThrows(ErroServidor::class.java) { c.servidor.salvarClienteOficina(s, Cliente("", "joao silva")) }
        val b = c.servidor.salvarClienteOficina(s, Cliente("", "Cooperativa Vale", documento = "11.222.333/0001-81"))
        c.servidor.salvarEquipamento(s, a.id, EquipamentoCliente("", "Trator A950", "F-12"))
        assertThrows(ErroServidor::class.java) { c.servidor.salvarEquipamento(s, b.id, EquipamentoCliente("", "Outro", "f-12")) }
        // técnico também cadastra no balcão; só o ADM desativa
        c.servidor.salvarClienteOficina(c.tec, Cliente("", "Sítio Boa Vista"))
        assertThrows(ErroServidor::class.java) { c.servidor.desativarCliente(c.tec, a.id) }
        c.servidor.desativarCliente(s, a.id)
        assertFalse(c.servidor.clientes(s).any { it.id == a.id })
        // outra empresa não vê
        assertTrue(c.servidor.clientes(c.admB).isEmpty())
    }

    @Test fun `busca por nome, telefone e frota`() {
        val c = cenarioComPlugin()
        val a = c.servidor.salvarClienteOficina(c.adm, Cliente("", "Agropecuária Rio Verde", telefone = "16 98888-7777"))
        c.servidor.salvarEquipamento(c.adm, a.id, EquipamentoCliente("", "XAG P100", "7781XP"))
        val l = c.servidor.clientes(c.adm)
        assertEquals(1, filtrarClientesOficina(l, "rio verde").size)
        assertEquals(1, filtrarClientesOficina(l, "88887").size)
        assertEquals(1, filtrarClientesOficina(l, "7781").size)
        assertEquals(0, filtrarClientesOficina(l, "outro").size)
    }
}
