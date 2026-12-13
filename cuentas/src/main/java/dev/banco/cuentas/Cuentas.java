package dev.banco.cuentas;

import java.time.LocalDate;
import java.util.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;

interface Cuentas extends JpaRepository<Cuenta, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Cuenta> findByNumeroCuenta(String numero);

    List<Cuenta> findByClienteIdOrderByNumeroCuenta(UUID id);
}

interface Movimientos extends JpaRepository<Movimiento, Long> {
    Optional<Movimiento> findFirstByNumeroCuentaOrderByFechaDescIdDesc(String numero);

    List<Movimiento> findByNumeroCuentaInAndFechaBetweenOrderByFechaDescIdDesc(
            List<String> numeros, LocalDate inicio, LocalDate fin);
}
