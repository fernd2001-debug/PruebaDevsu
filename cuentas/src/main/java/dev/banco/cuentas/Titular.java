package dev.banco.cuentas;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
class Titular {
    @Id UUID clienteId;
    String nombre;
    boolean estado;
    long ultimoEvento;
}
