package br.com.ingressos.notification.adapter.directory

import br.com.ingressos.notification.application.RecipientDirectory
import java.util.UUID
import org.springframework.stereotype.Component

/**
 * Endereço falso por comprador, enquanto a Identidade não existe. O domínio .invalid é reservado:
 * nenhum e-mail para ele chega a alguém de verdade.
 */
@Component
class FakeRecipientDirectory : RecipientDirectory {

    override fun emailOf(buyerId: UUID) = "comprador-$buyerId@exemplo.invalid"
}
