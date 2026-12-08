package br.com.ingressos.principal.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.ingressos.shared.DomainRuleViolation;
import br.com.ingressos.shared.OrganizationId;
import org.junit.jupiter.api.Test;

class EventTest {

    private final Event event = Event.draft(EventId.random(), OrganizationId.random(), "  Show da Banda  ");

    @Test
    void startsAsDraftWithTrimmedName() {
        assertThat(event.status()).isEqualTo(EventStatus.DRAFT);
        assertThat(event.name()).isEqualTo("Show da Banda");
    }

    @Test
    void submitsAndApproves() {
        EventSubmitted submitted = event.submit();
        EventApproved approved = event.approve();

        assertThat(submitted.eventId()).isEqualTo(event.id());
        assertThat(approved.organizationId()).isEqualTo(event.organizationId());
        assertThat(event.isApproved()).isTrue();
    }

    @Test
    void rejectionReturnsToDraftWithReason() {
        event.submit();
        event.reject("Faltou a classificação etária");

        assertThat(event.status()).isEqualTo(EventStatus.DRAFT);
        assertThat(event.rejectionReason()).isEqualTo("Faltou a classificação etária");
    }

    @Test
    void resubmissionClearsPreviousRejectionReason() {
        event.submit();
        event.reject("Faltou a classificação etária");
        event.rename("Show da Banda (14 anos)");
        event.submit();

        assertThat(event.rejectionReason()).isNull();
    }

    @Test
    void cannotApproveWithoutSubmitting() {
        assertThatThrownBy(event::approve)
                .isInstanceOf(DomainRuleViolation.class)
                .hasMessageContaining("aprovar");
    }

    @Test
    void cannotRejectWithoutReason() {
        event.submit();

        assertThatThrownBy(() -> event.reject("  ")).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void cannotRenameAfterSubmitting() {
        event.submit();

        assertThatThrownBy(() -> event.rename("Outro nome")).isInstanceOf(DomainRuleViolation.class);
    }

    @Test
    void rejectsBlankOrTooLongName() {
        assertThatThrownBy(() -> event.rename(" ")).isInstanceOf(DomainRuleViolation.class);
        assertThatThrownBy(() -> event.rename("x".repeat(Event.MAX_NAME_LENGTH + 1)))
                .isInstanceOf(DomainRuleViolation.class);
    }
}
