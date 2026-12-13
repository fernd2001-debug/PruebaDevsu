package dev.banco.clientes;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
class ApiTest {
    @Autowired MockMvc api;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired Clientes clientes;
    private static final String DATOS = """
            {"nombre":"Jose","genero":"M","edad":34,"identificacion":"%s","direccion":"Otavalo",
            "telefono":"098254785","contrasena":"1234","estado":true}
            """;

    private UUID crear(String identificacion) throws Exception {
        var resultado = api.perform(post("/api/clientes").contentType("application/json")
                        .content(DATOS.formatted(identificacion)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.clienteId").exists())
                .andExpect(jsonPath("$.claveHash").doesNotExist()).andExpect(jsonPath("$.contrasena").doesNotExist())
                .andReturn();
        return UUID.fromString(json.readTree(resultado.getResponse().getContentAsByteArray()).get("clienteId").asText());
    }

    @Test
    void crearEmiteEventoSinExponerClave() throws Exception {
        UUID id = crear("101");
        assertEquals("Jose", jdbc.queryForObject("select nombre from eventos_cliente where cliente_id=?", String.class, id));
        assertNotEquals("1234", jdbc.queryForObject("select clave_hash from cliente where cliente_id=?", String.class, id));
        assertTrue(clientes.findById(id).orElseThrow().verificaClave("1234"));
    }

    @Test
    void reemplazoYBajaSeReflejanEnLaApiYEnLosEventos() throws Exception {
        UUID id = crear("102");
        String ruta = "/api/clientes/" + id;
        api.perform(put(ruta).contentType("application/json")
                        .content(DATOS.formatted("102").replace("Jose", "Juan").replace("1234", "5678")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.clienteId").value(id.toString()));
        api.perform(get(ruta)).andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value("Juan"))
                .andExpect(jsonPath("$.claveHash").doesNotExist());
        Cliente cliente = clientes.findById(id).orElseThrow();
        assertTrue(cliente.verificaClave("5678"));
        assertFalse(cliente.verificaClave("1234"));
        api.perform(delete(ruta)).andExpect(status().isNoContent());
        api.perform(get(ruta)).andExpect(status().isNotFound());
        api.perform(get("/api/clientes")).andExpect(jsonPath("$[?(@.identificacion == '102')]").isEmpty());
        api.perform(delete(ruta)).andExpect(status().isNotFound());
        api.perform(post("/api/clientes").contentType("application/json").content(DATOS.formatted("102")))
                .andExpect(status().isConflict());
        assertEquals(List.of(true, true, false), jdbc.queryForList(
                "select estado from eventos_cliente where cliente_id=? order by id", Boolean.class, id));
    }

    @Test
    void espaciosNoPermitenDuplicarLaIdentificacion() throws Exception {
        crear("103");
        api.perform(post("/api/clientes").contentType("application/json").content(DATOS.formatted(" 103 ")))
                .andExpect(status().isConflict());
        assertEquals(1, jdbc.queryForObject("select count(*) from persona where trim(identificacion)='103'", Integer.class));
    }

    @Test
    @Sql(statements = "alter table eventos_cliente add constraint fallo_evento check (nombre <> 'SinEvento')")
    @Sql(statements = "alter table eventos_cliente drop constraint fallo_evento", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    void siFallaElEventoSeRevierteElAltaCompleta() throws Exception {
        api.perform(post("/api/clientes").contentType("application/json")
                        .content(DATOS.formatted("105").replace("Jose", "SinEvento")))
                .andExpect(status().isConflict());
        assertEquals(0, jdbc.queryForObject("select count(*) from persona where identificacion='105'", Integer.class));
        assertEquals(0, jdbc.queryForObject("select count(*) from eventos_cliente where nombre='SinEvento'", Integer.class));
    }

    @Test
    void datosInvalidosNoCreanClientes() throws Exception {
        String valido = DATOS.formatted("104");
        for (String cuerpo : List.of(valido.replace("34,", "34.9,"), valido.replace("34,", "131,"),
                valido.replace("true", "2"), valido.replace("Jose", "X".repeat(256)),
                valido.replace("1234", " "), valido.replace("Jose", "  "),
                valido.replace("true", "true,\"estado\":false"), valido.replace("true", "true,\"eliminado\":false"),
                valido + "{}")) {
            api.perform(post("/api/clientes").contentType("application/json").content(cuerpo))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.mensaje").isNotEmpty());
        }
        assertEquals(0, jdbc.queryForObject("select count(*) from persona where identificacion='104'", Integer.class));
    }
}
