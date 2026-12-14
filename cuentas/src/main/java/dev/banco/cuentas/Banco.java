package dev.banco.cuentas;

import jakarta.persistence.EntityManager;
import java.util.*;
import java.time.*;
import java.math.BigDecimal;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

record Apertura(@NotNull UUID clienteId, @NotNull @Pattern(regexp="[0-9]{1,30}") String numeroCuenta,
                @NotNull @Pattern(regexp="Ahorros|Corriente") String tipoCuenta,
                @NotNull @PositiveOrZero @Digits(integer=17,fraction=2) BigDecimal saldoInicial,
                @NotNull Boolean estado) {}
record Operacion(@NotNull @Pattern(regexp="[0-9]{1,30}") String numeroCuenta,
                 @NotNull @Digits(integer=17,fraction=2) BigDecimal valor, String fecha) {}
record Reporte(String cliente, List<Cuenta> cuentas, List<Movimiento> movimientos) {}

@Service
@Transactional
class Banco {
    private final EntityManager em;
    private final Cuentas cuentas;
    private final Movimientos movimientos;

    Banco(EntityManager em, Cuentas cuentas, Movimientos movimientos) {
        this.em = em;
        this.cuentas = cuentas;
        this.movimientos = movimientos;
    }

    private Titular titular(UUID id) {
        Titular t = em.find(Titular.class, id);
        if (t == null) throw new ResponseStatusException(NOT_FOUND, "Cliente inexistente o pendiente de sincronizar");
        return t;
    }

    private void validarActivo(UUID id) {
        if (!titular(id).estado) throw new ResponseStatusException(CONFLICT, "Cliente inactivo");
    }

    Cuenta abrir(Apertura datos) {
        validarActivo(datos.clienteId());
        Cuenta c = new Cuenta();
        c.numeroCuenta = datos.numeroCuenta();
        c.tipoCuenta = datos.tipoCuenta();
        c.clienteId = datos.clienteId();
        c.saldoInicial = datos.saldoInicial();
        c.saldoDisponible = c.saldoInicial;
        c.estado = datos.estado();
        // Con el número ya asignado, save podría actualizar una cuenta existente.
        em.persist(c);
        // El repositorio traduce la violación de clave única a una excepción de Spring.
        cuentas.flush();
        return c;
    }

    private Cuenta bloquear(String numero) {
        return cuentas.findByNumeroCuenta(numero)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Cuenta inexistente"));
    }

    Cuenta cambiarEstado(String numero, boolean estado) {
        Cuenta c = bloquear(numero);
        if (estado) validarActivo(c.clienteId);
        c.estado = estado;
        return c;
    }

    Movimiento registrar(Operacion op) {
        // Si llegan dos retiros a la vez, el segundo debe leer el saldo que dejó el primero.
        Cuenta c = bloquear(op.numeroCuenta());
        validarActivo(c.clienteId);
        LocalDate hoy = LocalDate.now(ZoneId.of("America/Bogota"));
        LocalDate fecha = op.fecha() == null ? hoy : Fechas.leer(op.fecha());
        // Insertar un movimiento antes del último obligaría a recalcular los saldos posteriores.
        var ultimo = movimientos.findFirstByNumeroCuentaOrderByFechaDescIdDesc(c.numeroCuenta);
        if (fecha.isAfter(hoy) || ultimo.filter(m -> fecha.isBefore(m.fecha)).isPresent()) {
            throw new ResponseStatusException(BAD_REQUEST, "Fecha futura o anterior al último movimiento");
        }
        if (op.valor().signum() == 0) throw new ResponseStatusException(BAD_REQUEST, "Valor cero");
        c.aplicar(op.valor());
        return movimientos.save(new Movimiento(c, fecha, op.valor()));
    }

    Movimiento describir(long id, String texto) {
        Movimiento m = movimientos.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Movimiento inexistente"));
        m.descripcion = texto;
        return m;
    }

    // Un depósito entre las dos consultas podría dejar el historial y el saldo desfasados.
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    Reporte reporte(UUID id, LocalDate inicio, LocalDate fin) {
        if (inicio.isAfter(fin)) throw new ResponseStatusException(BAD_REQUEST, "Rango invertido");
        String nombre = titular(id).nombre;
        // El rango de fechas solo filtra los movimientos. Las cuentas sin actividad también se muestran.
        var lista = cuentas.findByClienteIdOrderByNumeroCuenta(id);
        var numeros = lista.stream().map(c -> c.numeroCuenta).toList();
        return new Reporte(nombre, lista, movimientos.findByNumeroCuentaInAndFechaBetweenOrderByFechaDescIdDesc(
                numeros, inicio, fin));
    }
}
