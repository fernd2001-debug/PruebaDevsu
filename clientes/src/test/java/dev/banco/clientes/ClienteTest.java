package dev.banco.clientes;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClienteTest {
    @Test
    void bajaDesactivaAlCliente() {
        Cliente cliente = new Cliente();
        cliente.estado = true;
        cliente.eliminar();
        assertTrue(cliente.eliminado);
        assertFalse(cliente.estado);
    }

    @Test
    void soloAceptaLaClaveCorrecta() {
        Cliente cliente = new Cliente();
        cliente.cambiarClave("1234");
        assertTrue(cliente.verificaClave("1234"));
        assertFalse(cliente.verificaClave("4321"));
    }
}
