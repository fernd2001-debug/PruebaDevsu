package dev.banco.cuentas;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class BancoTest {
    @Autowired MockMvc api;
    @Autowired JdbcTemplate jdbc;
    @Autowired ConsumidorClientes consumidor;
    @Autowired Banco banco;
    @Autowired Movimientos movimientos;

    UUID abrir(String numero) throws Exception {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into eventos_cliente(cliente_id,nombre,estado) values (?,?,true)", id, "Marianela");
        consumidor.consumir();
        abrir(numero, id);
        return id;
    }

    void abrir(String numero, UUID id) throws Exception {
        api.perform(post("/api/cuentas").contentType("application/json").content("""
                {"numeroCuenta":"%s","tipoCuenta":"Corriente","clienteId":"%s","saldoInicial":100,"estado":true}
                """.formatted(numero,id))).andExpect(status().isCreated());
    }

    private void operar(String cuenta, String valor, String fecha, int codigo) throws Exception {
        api.perform(post("/api/movimientos").contentType("application/json").content("""
                {"numeroCuenta":"%s","valor":%s,"fecha":"%s"}
                """.formatted(cuenta, valor, fecha))).andExpect(status().is(codigo));
    }

    private void comprobarCuenta(String cuenta, int saldo, int cantidad) throws Exception {
        api.perform(get("/api/cuentas/" + cuenta)).andExpect(status().isOk())
                .andExpect(jsonPath("$.saldoDisponible").value(saldo));
        assertEquals(cantidad, jdbc.queryForObject(
                "select count(*) from movimiento where numero_cuenta=?", Integer.class, cuenta));
    }

    @Test
    void depositoYRechazoConservanElHistorial() throws Exception {
        UUID cliente = abrir("225487");
        String json = """
                {"numeroCuenta":"225487","valor":%d,"fecha":"2022-02-10"}
                """;
        api.perform(post("/api/movimientos").contentType("application/json").content(json.formatted(600)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.saldo").value(700));
        api.perform(post("/api/movimientos").contentType("application/json").content(json.formatted(-701)))
                .andExpect(status().is(422)).andExpect(jsonPath("$.mensaje").value("Saldo no disponible"));
        api.perform(get("/api/reportes").param("cliente",cliente.toString()).param("fecha","2022-02-10,2022-02-10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cuentas[0].saldoDisponible").value(700))
                .andExpect(jsonPath("$.movimientos.length()").value(1));
    }

    @Test
    void numeroDuplicadoNoReemplazaLaCuenta() throws Exception {
        UUID id = abrir("987654");
        api.perform(post("/api/cuentas").contentType("application/json").content("""
                {"numeroCuenta":"987654","tipoCuenta":"Ahorros","clienteId":"%s","saldoInicial":5,"estado":true}
                """.formatted(id))).andExpect(status().isConflict());
        api.perform(get("/api/cuentas/987654"))
                .andExpect(jsonPath("$.saldoDisponible").value(100))
                .andExpect(jsonPath("$.tipoCuenta").value("Corriente"));
    }

    @Test
    void dosRetirosCompitenPorElMismoSaldo() throws Exception {
        abrir("123");
        var inicio = new CyclicBarrier(2);
        Callable<Integer> retirar = () -> {
            inicio.await(5, TimeUnit.SECONDS);
            try {
                banco.registrar(new Operacion("123", BigDecimal.valueOf(-80), null));
                return 201;
            } catch (ResponseStatusException e) {
                return e.getStatusCode().value();
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(retirar);
            var b = pool.submit(retirar);
            assertEquals(java.util.Set.of(201,422), java.util.Set.of(a.get(),b.get()));
        }
        comprobarCuenta("123", 20, 1);
    }

    @Test
    void aceptaCentavosYRetirosTotalesSinPermitirSobregiro() throws Exception {
        abrir("001");
        operar("001", "0.10", "2022-02-10", 201);
        operar("001", "-100.10", "2022-02-10", 201);
        operar("001", "-0.01", "2022-02-10", 422);
        comprobarCuenta("001", 0, 2);
    }

    @Test
    void operacionesInvalidasNoCambianElSaldoNiElHistorial() throws Exception {
        abrir("002");
        operar("002", "1", "2022-02-10", 201);
        for (String fecha : List.of("", "0000-01-01", "2022-02-09", "2022-02-29", "9999-01-01", "2022-02-11T12:00:00")) {
            operar("002", "5", fecha, 400);
        }
        for (String valor : List.of("0", "0.001", "100000000000000000", "null")) {
            operar("002", valor, "2022-02-10", 400);
        }
        operar("002", "99999999999999999.99", "2022-02-10", 422);
        operar("002X", "5", "2022-02-10", 400);
        operar("999999", "5", "2022-02-10", 404);
        comprobarCuenta("002", 101, 1);
    }

    // La restricción permite abrir la cuenta y fuerza el fallo al actualizar el saldo.
    @Test
    @Sql(statements = "alter table cuenta add constraint fallo_saldo check (numero_cuenta <> '009' or saldo_disponible = 100)")
    @Sql(statements = "alter table cuenta drop constraint fallo_saldo", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void siFallaLaActualizacionDeSaldoSeRevierteElMovimientoInsertado() throws Exception {
        abrir("009");
        operar("009", "1", "2022-02-10", 409);
        comprobarCuenta("009", 100, 0);
    }

    @Test
    void cuentaInactivaRechazaOperacionesHastaReactivacion() throws Exception {
        abrir("003");
        String ruta = "/api/cuentas/003";
        api.perform(patch(ruta).contentType("application/json").content("{\"estado\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value(false));
        api.perform(patch(ruta).contentType("application/json").content("{\"estado\":2}"))
                .andExpect(status().isBadRequest());
        operar("003", "-5", "2022-02-10", 409);
        operar("003", "5", "2022-02-10", 409);
        comprobarCuenta("003", 100, 0);
        api.perform(patch(ruta).contentType("application/json").content("{\"estado\":true}"))
                .andExpect(status().isOk());
        operar("003", "-5", "2022-02-10", 201);
        comprobarCuenta("003", 95, 1);
    }

    @Test
    void reprocesarUnEventoViejoNoReactivaAlTitular() throws Exception {
        UUID id = abrir("004");
        jdbc.update("insert into eventos_cliente(cliente_id,nombre,estado) values (?,?,false)", id, "Nueva");
        consumidor.consumir();
        jdbc.update("update eventos_cliente set procesado=false where cliente_id=? and estado=true", id);
        consumidor.consumir();
        assertEquals("Nueva", jdbc.queryForObject("select nombre from titular where cliente_id=?", String.class, id));
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from eventos_cliente where cliente_id=? and procesado=false", Integer.class, id));
        operar("004", "-5", "2022-02-10", 409);
        api.perform(post("/api/cuentas").contentType("application/json").content("""
                {"numeroCuenta":"405","tipoCuenta":"Ahorros","clienteId":"%s","saldoInicial":0,"estado":true}
                """.formatted(id))).andExpect(status().isConflict());
        comprobarCuenta("004", 100, 0);
    }

    @Test
    void anotarNoPermiteReescribirElImporte() throws Exception {
        abrir("005");
        operar("005", "-5", "2022-02-10", 201);
        long id = movimientos.findFirstByNumeroCuentaOrderByFechaDescIdDesc("005").orElseThrow().id;
        String ruta = "/api/movimientos/" + id;
        api.perform(patch(ruta).contentType("application/json").content("{\"descripcion\":\"Nota\",\"valor\":10}"))
                .andExpect(status().isBadRequest());
        api.perform(patch(ruta).contentType("application/json").content("{\"descripcion\":\"Nota\"}"))
                .andExpect(status().isOk());
        api.perform(get(ruta)).andExpect(jsonPath("$.descripcion").value("Nota"))
                .andExpect(jsonPath("$.valor").value(-5)).andExpect(jsonPath("$.saldo").value(95))
                .andExpect(jsonPath("$.tipoMovimiento").value("Retiro"));
        comprobarCuenta("005", 95, 1);
    }

    @Test
    void reporteIncluyeExtremosYCuentasSinOperacionesYExcluyeOtrosClientes() throws Exception {
        UUID id = abrir("006");
        abrir("007", id);
        abrir("008");
        operar("008", "300", "2022-02-10", 201);
        operar("006", "1", "2022-02-07", 201);
        operar("006", "2", "2022-02-08", 201);
        operar("006", "-3", "2022-02-10", 201);
        operar("006", "4", "2022-02-10", 201);
        operar("006", "5", "2022-02-11", 201);
        api.perform(get("/api/reportes").param("cliente", id.toString()).param("fecha", "2022-02-08,2022-02-10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cuentas.length()").value(2))
                .andExpect(jsonPath("$.cuentas[0].saldoDisponible").value(109))
                .andExpect(jsonPath("$.cuentas[1].numeroCuenta").value("007"))
                .andExpect(jsonPath("$.movimientos.length()").value(3))
                .andExpect(jsonPath("$.movimientos[0].saldo").value(104))
                .andExpect(jsonPath("$.movimientos[1].saldo").value(100))
                .andExpect(jsonPath("$.movimientos[2].saldo").value(103));
    }

    @Test
    void reporteValidaParametrosYTitular() throws Exception {
        String id = UUID.randomUUID().toString();
        api.perform(get("/api/reportes").param("cliente", id))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        for (String rango : List.of("2022-02-10", "2022-02-10,2022-02-09", "2022-02-30,2022-03-01")) {
            api.perform(get("/api/reportes").param("cliente", id).param("fecha", rango))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        }
        api.perform(get("/api/reportes").param("cliente", id).param("fecha", "2022-02-08,2022-02-10"))
                .andExpect(status().isNotFound());
    }
}
