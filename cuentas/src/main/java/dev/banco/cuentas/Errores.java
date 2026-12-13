package dev.banco.cuentas;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
class Errores {
    record ErrorApi(String mensaje) {}

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ErrorApi> negocio(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(new ErrorApi(error.getReason()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorApi> conflicto() {
        return ResponseEntity.status(409).body(new ErrorApi("Conflicto de datos o clave duplicada"));
    }

    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorApi> invalido() {
        return ResponseEntity.badRequest().body(new ErrorApi("Revise los campos y sus formatos"));
    }
}
