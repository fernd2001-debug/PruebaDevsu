package dev.banco.cuentas;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class Fechas {
    private Fechas() {}

    static LocalDate leer(String texto) {
        try {
            LocalDate fecha = LocalDate.parse(texto);
            if (fecha.getYear() >= 1 && fecha.getYear() <= 9999) return fecha;
        } catch (DateTimeParseException ignored) {
            // También se rechazan días inexistentes y fechas con hora.
        }
        throw new ResponseStatusException(BAD_REQUEST, "Use una fecha válida en formato AAAA-MM-DD");
    }
}
