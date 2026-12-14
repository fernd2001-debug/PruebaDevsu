package dev.banco.clientes;

import java.util.*;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.NOT_FOUND;

record Datos(@NotBlank @Size(max=255) String nombre, @NotBlank @Size(max=255) String genero,
             @NotNull @Min(0) @Max(130) Integer edad, @NotBlank @Size(max=255) String identificacion,
             @NotBlank @Size(max=255) String direccion, @NotBlank @Size(max=255) String telefono,
             @NotBlank @Size(min=4, max=18) String contrasena, @NotNull Boolean estado) {
    Datos {
        // Evita duplicados por espacios al inicio o al final de la identificación.
        if (identificacion != null) identificacion = identificacion.strip();
    }
}

record Vista(UUID clienteId, String nombre, String genero, int edad, String identificacion,
             String direccion, String telefono, boolean estado) {
    static Vista de(Cliente c) {
        return new Vista(c.clienteId, c.nombre, c.genero, c.edad, c.identificacion,
                c.direccion, c.telefono, c.estado);
    }
}

@Service
@Transactional
class ServicioClientes {
    private final Clientes clientes;
    private final JdbcTemplate jdbc;

    ServicioClientes(Clientes clientes, JdbcTemplate jdbc) {
        this.clientes = clientes;
        this.jdbc = jdbc;
    }

    List<Vista> listar() {
        return clientes.findByEliminadoFalse().stream().map(Vista::de).toList();
    }

    Cliente buscar(UUID id) {
        return clientes.findByClienteIdAndEliminadoFalse(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Cliente inexistente"));
    }

    Vista guardar(UUID id, Datos datos) {
        Cliente c = id == null ? new Cliente() : buscar(id);
        c.nombre = datos.nombre();
        c.genero = datos.genero();
        c.edad = datos.edad();
        c.identificacion = datos.identificacion();
        c.direccion = datos.direccion();
        c.telefono = datos.telefono();
        c.cambiarClave(datos.contrasena());
        c.estado = datos.estado();
        return publicar(c);
    }

    void eliminar(UUID id) {
        Cliente c = buscar(id);
        c.eliminar();
        publicar(c);
    }

    private Vista publicar(Cliente c) {
        // Si falla el registro del evento, se revierte también el cambio del cliente.
        clientes.saveAndFlush(c);
        jdbc.update("insert into eventos_cliente(cliente_id,nombre,estado) values (?,?,?)",
                c.clienteId, c.nombre, c.estado);
        return Vista.de(c);
    }
}
