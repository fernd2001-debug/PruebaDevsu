package dev.banco.cuentas;

import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
class ApiBanco {
    private final Banco banco;
    private final Cuentas cuentas;
    private final Movimientos movimientos;

    ApiBanco(Banco banco, Cuentas cuentas, Movimientos movimientos) {
        this.banco = banco;
        this.cuentas = cuentas;
        this.movimientos = movimientos;
    }

    @PostMapping("/cuentas")
    @ResponseStatus(CREATED)
    Cuenta abrir(@Valid @RequestBody Apertura datos) {
        return banco.abrir(datos);
    }

    @GetMapping("/cuentas")
    List<Cuenta> listar() {
        return cuentas.findAll();
    }

    @GetMapping("/cuentas/{numero}")
    Cuenta ver(@PathVariable String numero) {
        return cuentas.findById(numero).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Cuenta inexistente"));
    }

    record Estado(@NotNull Boolean estado) {}

    @PatchMapping("/cuentas/{numero}")
    Cuenta cambiarEstado(@PathVariable String numero, @Valid @RequestBody Estado cambio) {
        return banco.cambiarEstado(numero, cambio.estado());
    }

    @PostMapping("/movimientos")
    @ResponseStatus(CREATED)
    Movimiento registrar(@Valid @RequestBody Operacion datos) {
        return banco.registrar(datos);
    }

    @GetMapping("/movimientos")
    List<Movimiento> historial() {
        return movimientos.findAll();
    }

    @GetMapping("/movimientos/{id}")
    Movimiento detalle(@PathVariable long id) {
        return movimientos.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Movimiento inexistente"));
    }

    record Nota(@NotBlank @Size(max=255) String descripcion) {}

    @PatchMapping("/movimientos/{id}")
    Movimiento describir(@PathVariable long id, @Valid @RequestBody Nota nota) {
        return banco.describir(id, nota.descripcion());
    }

    @GetMapping("/reportes")
    Reporte reporte(@RequestParam UUID cliente, @RequestParam String fecha) {
        String[] rango = fecha.split(",", -1);
        if (rango.length != 2) {
            throw new ResponseStatusException(BAD_REQUEST, "Use fecha=AAAA-MM-DD,AAAA-MM-DD");
        }
        return banco.reporte(cliente, Fechas.leer(rango[0]), Fechas.leer(rango[1]));
    }
}
