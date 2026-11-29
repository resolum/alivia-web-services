package com.resolum.alivia.assistance.application.internal.eventhandlers;

import com.resolum.alivia.assistance.application.internal.outboundservices.acl.ExternalIamService;
import com.resolum.alivia.assistance.domain.model.commands.CreateAssistedPersonCommand;
import com.resolum.alivia.assistance.domain.model.valueobjects.Kinship;
import com.resolum.alivia.assistance.domain.model.valueobjects.MobilityLevel;
import com.resolum.alivia.assistance.domain.repositories.AssistedPersonRepository;
import com.resolum.alivia.assistance.domain.repositories.RelativeRepository;
import com.resolum.alivia.assistance.domain.services.AssistedPersonCommandService;
import com.resolum.alivia.profiles.domain.model.aggregates.Household;
import com.resolum.alivia.profiles.domain.model.commands.CreateHouseholdCommand;
import com.resolum.alivia.profiles.domain.model.queries.GetActiveHouseholdByUserIdQuery;
import com.resolum.alivia.profiles.domain.services.HouseholdCommandService;
import com.resolum.alivia.profiles.domain.services.HouseholdQueryService;
import com.resolum.alivia.shared.domain.model.valueobjects.UserId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Gives the demo family/caregiver account a household it belongs to and one assisted person living there, on local
 * startup, so the portal flow can be tried without going through the installation first.
 * shortcut: uses the Profiles household services directly (dev-only seed); add a ProfilesContextFacade method if
 * this ever runs outside dev.
 */
@Slf4j
@Component
@Profile("dev")
public class DemoAssistedPersonInitializer {

    private final ExternalIamService externalIamService;
    private final RelativeRepository relativeRepository;
    private final AssistedPersonRepository assistedPersonRepository;
    private final AssistedPersonCommandService assistedPersonCommandService;
    private final HouseholdCommandService householdCommandService;
    private final HouseholdQueryService householdQueryService;
    private final String email;

    public DemoAssistedPersonInitializer(ExternalIamService externalIamService,
                                         RelativeRepository relativeRepository,
                                         AssistedPersonRepository assistedPersonRepository,
                                         AssistedPersonCommandService assistedPersonCommandService,
                                         HouseholdCommandService householdCommandService,
                                         HouseholdQueryService householdQueryService,
                                         @Value("${alivia.iam.demo-caregiver.email:familia@alivia.com}") String email) {
        this.externalIamService = externalIamService;
        this.relativeRepository = relativeRepository;
        this.assistedPersonRepository = assistedPersonRepository;
        this.assistedPersonCommandService = assistedPersonCommandService;
        this.householdCommandService = householdCommandService;
        this.householdQueryService = householdQueryService;
        this.email = email;
    }

    // Runs after DemoCaregiverInitializer (@Order(1)) has committed the account.
    @Order(2)
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        var userId = externalIamService.findUserIdByEmail(email).orElse(null);
        if (userId == null) {
            return;
        }
        // The account becomes the PRINCIPAL member, which is what GET /households/mine looks for.
        Long householdId = householdQueryService.handle(new GetActiveHouseholdByUserIdQuery(new UserId(userId)))
                .map(Household::getId)
                .orElseGet(() -> householdCommandService.handle(new CreateHouseholdCommand("Hogar Demo",
                        "51987654321", email, "Av. Demo 123", "Miraflores", "Lima",
                        null, null, null, null, userId)));

        var relative = relativeRepository.findByUserId(new UserId(userId));
        if (relative.isEmpty()) {
            var command = new CreateAssistedPersonCommand(null, null, null, null, "51987654322",
                    "Rosa", "Demo", "70000002", LocalDate.of(1945, 5, 10), householdId,
                    Kinship.PARENT, MobilityLevel.PARTIAL, "Familia Demo", "51987654321", true, userId);
            Long id = assistedPersonCommandService.handle(command);
            log.info("Seeded demo assisted person {} in household {} for account {}", id, householdId, userId);
            return;
        }
        // Persons seeded before the household existed are moved into it.
        for (var person : assistedPersonRepository.findAllByRelativeId(relative.get().getId())) {
            if (person.getHouseholdId() == null) {
                person.updateCareDetails(householdId, null, null, null);
                assistedPersonRepository.save(person);
                log.info("Linked demo assisted person {} to household {}", person.getId(), householdId);
            }
        }
    }
}
