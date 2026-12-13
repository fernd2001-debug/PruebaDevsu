package dev.banco.clientes;

import jakarta.validation.Valid;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/clientes")
class ApiClientes {
    private final ServicioClientes servicio;

    ApiClientes(ServicioClientes servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    List<Vista> listar() {
        return servicio.listar();
    }

    @GetMapping("/{id}")
    Vista ver(@PathVariable UUID id) {
        return Vista.de(servicio.buscar(id));
    }

    @PostMapping
    @ResponseStatus(CREATED)
    Vista crear(@Valid @RequestBody Datos datos) {
        return servicio.guardar(null, datos);
    }

    @PutMapping("/{id}")
    Vista actualizar(@PathVariable UUID id, @Valid @RequestBody Datos datos) {
        return servicio.guardar(id, datos);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(NO_CONTENT)
    void eliminar(@PathVariable UUID id) {
        servicio.eliminar(id);
    }
}
