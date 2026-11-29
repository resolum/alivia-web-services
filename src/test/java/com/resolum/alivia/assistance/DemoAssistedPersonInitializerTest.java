package com.resolum.alivia.assistance;

import com.resolum.alivia.assistance.application.internal.eventhandlers.DemoAssistedPersonInitializer;
import com.resolum.alivia.assistance.application.internal.outboundservices.acl.ExternalIamService;
import com.resolum.alivia.assistance.domain.model.aggregates.AssistedPerson;
import com.resolum.alivia.assistance.domain.model.aggregates.Relative;
import com.resolum.alivia.assistance.domain.model.commands.CreateAssistedPersonCommand;
import com.resolum.alivia.assistance.domain.repositories.AssistedPersonRepository;
import com.resolum.alivia.assistance.domain.repositories.RelativeRepository;
import com.resolum.alivia.assistance.domain.services.AssistedPersonCommandService;
import com.resolum.alivia.profiles.domain.model.aggregates.Household;
import com.resolum.alivia.profiles.domain.model.commands.CreateHouseholdCommand;
import com.resolum.alivia.profiles.domain.model.queries.GetActiveHouseholdByUserIdQuery;
import com.resolum.alivia.profiles.domain.services.HouseholdCommandService;
import com.resolum.alivia.profiles.domain.services.HouseholdQueryService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DemoAssistedPersonInitializerTest {

    private final ExternalIamService iamService = mock(ExternalIamService.class);
    private final RelativeRepository relativeRepository = mock(RelativeRepository.class);
    private final AssistedPersonRepository assistedPersonRepository = mock(AssistedPersonRepository.class);
    private final AssistedPersonCommandService commandService = mock(AssistedPersonCommandService.class);
    private final HouseholdCommandService householdCommandService = mock(HouseholdCommandService.class);
    private final HouseholdQueryService householdQueryService = mock(HouseholdQueryService.class);
    private final DemoAssistedPersonInitializer initializer = new DemoAssistedPersonInitializer(iamService,
            relativeRepository, assistedPersonRepository, commandService, householdCommandService,
            householdQueryService, "familia@alivia.com");

    @Test
    void skipsWhenDemoAccountIsMissing() {
        when(iamService.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.empty());

        initializer.initialize();

        verifyNoInteractions(householdCommandService, commandService);
    }

    @Test
    void createsHouseholdAndAssistedPersonLivingThere() {
        when(iamService.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.of(3L));
        when(householdQueryService.handle(any(GetActiveHouseholdByUserIdQuery.class))).thenReturn(Optional.empty());
        when(householdCommandService.handle(any(CreateHouseholdCommand.class))).thenReturn(10L);
        when(relativeRepository.findByUserId(any())).thenReturn(Optional.empty());

        initializer.initialize();

        var household = ArgumentCaptor.forClass(CreateHouseholdCommand.class);
        verify(householdCommandService).handle(household.capture());
        assertEquals(3L, household.getValue().responsibleUserId());
        var person = ArgumentCaptor.forClass(CreateAssistedPersonCommand.class);
        verify(commandService).handle(person.capture());
        assertEquals(10L, person.getValue().householdId());
        assertEquals(3L, person.getValue().userId());
    }

    @Test
    void movesExistingPersonWithoutHouseholdIntoTheAccountHousehold() {
        var household = mock(Household.class);
        when(household.getId()).thenReturn(10L);
        var relative = mock(Relative.class);
        when(relative.getId()).thenReturn(7L);
        var homeless = mock(AssistedPerson.class);
        // Mockito answers 0L for a Long getter; the seed looks for null.
        when(homeless.getHouseholdId()).thenReturn(null);
        var housed = mock(AssistedPerson.class);
        when(housed.getHouseholdId()).thenReturn(20L);
        when(iamService.findUserIdByEmail("familia@alivia.com")).thenReturn(Optional.of(3L));
        when(householdQueryService.handle(any(GetActiveHouseholdByUserIdQuery.class))).thenReturn(Optional.of(household));
        when(relativeRepository.findByUserId(any())).thenReturn(Optional.of(relative));
        when(assistedPersonRepository.findAllByRelativeId(7L)).thenReturn(List.of(homeless, housed));

        initializer.initialize();

        verify(homeless).updateCareDetails(10L, null, null, null);
        verify(assistedPersonRepository).save(homeless);
        verify(housed, never()).updateCareDetails(any(), any(), any(), any());
        verifyNoInteractions(householdCommandService, commandService);
    }
}
