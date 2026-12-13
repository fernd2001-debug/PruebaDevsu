package dev.banco.clientes;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Inheritance(strategy = InheritanceType.JOINED)
public abstract class Persona {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    UUID clienteId;
    @Version long version;
    String nombre;
    String genero;
    int edad;
    @Column(unique = true)
    String identificacion;
    String direccion;
    String telefono;
}
