package dev.banco.cuentas;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Entity
public class Cuenta {
    @Id public String numeroCuenta;
    public UUID clienteId;
    public String tipoCuenta;
    @Column(precision=19, scale=2) public BigDecimal saldoInicial;
    @Column(precision=19, scale=2) public BigDecimal saldoDisponible;
    public boolean estado;

    void aplicar(BigDecimal valor) {
        if (!estado) throw new ResponseStatusException(CONFLICT, "Cuenta inactiva");
        BigDecimal nuevo = saldoDisponible.add(valor);
        if (nuevo.signum() < 0) {
            throw new ResponseStatusException(UNPROCESSABLE_ENTITY, "Saldo no disponible");
        }
        // NUMERIC(19,2) deja 17 dígitos para la parte entera del saldo.
        if (nuevo.compareTo(BigDecimal.TEN.pow(17)) >= 0) {
            throw new ResponseStatusException(UNPROCESSABLE_ENTITY, "Saldo fuera de rango");
        }
        saldoDisponible = nuevo;
    }
}
