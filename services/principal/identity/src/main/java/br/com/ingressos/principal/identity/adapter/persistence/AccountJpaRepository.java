package br.com.ingressos.principal.identity.adapter.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AccountJpaRepository extends JpaRepository<AccountEntity, UUID> {

    boolean existsByCpfLookup(byte[] cpfLookup);

    boolean existsByEmail(String email);

    Optional<AccountEntity> findByEmail(String email);
}
