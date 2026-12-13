package dev.banco.clientes;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

interface Clientes extends JpaRepository<Cliente, UUID> {
    List<Cliente> findByEliminadoFalse();
    Optional<Cliente> findByClienteIdAndEliminadoFalse(UUID id);
}
