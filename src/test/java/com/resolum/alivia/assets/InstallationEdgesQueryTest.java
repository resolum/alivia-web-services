package com.resolum.alivia.assets;

import com.resolum.alivia.assets.application.internal.queryservices.HouseholdDeviceRegistryQueryServiceImpl;
import com.resolum.alivia.assets.domain.model.aggregates.HouseholdDeviceRegistry;
import com.resolum.alivia.assets.domain.model.queries.GetInstallationEdgesQuery;
import com.resolum.alivia.assets.domain.model.valueobjects.InstallationEdges;
import com.resolum.alivia.assets.infrastructure.persistence.jpa.repositories.HouseholdDeviceRegistryRepository;
import com.resolum.alivia.shared.domain.model.valueobjects.InstallationId;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The edges assigned to an installation, as the registry of its home keeps them. */
class InstallationEdgesQueryTest {

    private final HouseholdDeviceRegistryRepository registries = mock(HouseholdDeviceRegistryRepository.class);
    private final HouseholdDeviceRegistryQueryServiceImpl queries = new HouseholdDeviceRegistryQueryServiceImpl(registries);

    @Test
    void the_edges_of_a_known_installation_are_read_from_its_registry() {
        var registry = mock(HouseholdDeviceRegistry.class);
        when(registry.getInstallationId()).thenReturn(new InstallationId(7L));
        when(registries.findByInstallationId(new InstallationId(7L))).thenReturn(Optional.of(registry));

        assertThat(queries.handle(new GetInstallationEdgesQuery(7L)))
                .contains(new InstallationEdges(7L, null, null, null));
    }

    @Test
    void an_unknown_or_missing_installation_has_no_edges() {
        when(registries.findByInstallationId(new InstallationId(8L))).thenReturn(Optional.empty());

        assertThat(queries.handle(new GetInstallationEdgesQuery(8L))).isEmpty();
        assertThat(queries.handle(new GetInstallationEdgesQuery(null))).isEmpty();
        assertThat(queries.handle((GetInstallationEdgesQuery) null)).isEmpty();
    }
}
