package dev.banco.cuentas;

import java.util.UUID;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class ConsumidorClientes {
    private final JdbcTemplate jdbc;
    private final EntityManager em;

    ConsumidorClientes(JdbcTemplate jdbc, EntityManager em) {
        this.jdbc = jdbc;
        this.em = em;
    }

    private record Evento(long id, UUID cliente, String nombre, boolean activo) {}

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void consumir() {
        var eventos = jdbc.query("""
                select id, cliente_id, nombre, estado from eventos_cliente
                where procesado=false order by id limit 100 for update
                """, (rs, i) -> new Evento(rs.getLong(1), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getBoolean(4)));
        for (Evento e : eventos) {
            Titular t = em.find(Titular.class, e.cliente());
            if (t == null) {
                t = new Titular();
                t.clienteId = e.cliente();
            }
            // Reprocesar el alta original no debe reactivar a un cliente dado de baja.
            if (e.id() > t.ultimoEvento) {
                t.nombre = e.nombre();
                t.estado = e.activo();
                t.ultimoEvento = e.id();
                em.persist(t);
            }
            jdbc.update("update eventos_cliente set procesado=true where id=?", e.id());
        }
    }
}
