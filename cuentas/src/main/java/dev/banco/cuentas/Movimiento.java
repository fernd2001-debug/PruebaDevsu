package dev.banco.cuentas;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
public class Movimiento {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String numeroCuenta;
    public LocalDate fecha;
    public String tipoMovimiento;
    @Column(precision=19, scale=2) public BigDecimal valor;
    @Column(precision=19, scale=2) public BigDecimal saldo;
    public String descripcion;

    protected Movimiento() {}

    Movimiento(Cuenta cuenta, LocalDate fecha, BigDecimal valor) {
        numeroCuenta = cuenta.numeroCuenta;
        this.fecha = fecha;
        this.valor = valor;
        tipoMovimiento = valor.signum() > 0 ? "Deposito" : "Retiro";
        saldo = cuenta.saldoDisponible;
    }
}
