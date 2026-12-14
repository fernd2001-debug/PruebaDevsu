package dev.banco.clientes;

import jakarta.persistence.Entity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Entity
public class Cliente extends Persona {
    private static final BCryptPasswordEncoder HASH = new BCryptPasswordEncoder();
    private String claveHash;
    boolean estado;
    boolean eliminado;

    void cambiarClave(String clave) {
        claveHash = HASH.encode(clave);
    }

    boolean verificaClave(String clave) {
        return HASH.matches(clave, claveHash);
    }

    void eliminar() {
        // Un cliente inactivo se puede reactivar. Al eliminarlo queda fuera de las consultas.
        estado = false;
        eliminado = true;
    }
}
