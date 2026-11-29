package com.resolum.alivia.iam.application.internal.eventhandlers;

import com.resolum.alivia.iam.application.internal.outboundservices.acl.ExternalProfilesService;
import com.resolum.alivia.iam.application.internal.outboundservices.hashing.HashingService;
import com.resolum.alivia.iam.domain.model.aggregates.User;
import com.resolum.alivia.iam.domain.model.valueobjects.AccessRole;
import com.resolum.alivia.iam.domain.model.valueobjects.PasswordHash;
import com.resolum.alivia.iam.domain.model.valueobjects.ProfileData;
import com.resolum.alivia.iam.domain.repositories.UserRepository;
import com.resolum.alivia.shared.domain.model.valueobjects.EmailAddress;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Creates a verified family/caregiver account for the users portal on local startup when its email is not registered.
 * CAREGIVER is the portal role: sign-up maps FAMILIAR and RELATIVE to it as well.
 */
@Slf4j
@Component
@Profile("dev")
public class DemoCaregiverInitializer {

    private final UserRepository userRepository;
    private final HashingService hashingService;
    private final ExternalProfilesService externalProfilesService;
    private final Clock clock;
    private final String email;
    private final String password;

    public DemoCaregiverInitializer(UserRepository userRepository,
                                    HashingService hashingService,
                                    ExternalProfilesService externalProfilesService,
                                    Clock clock,
                                    @Value("${alivia.iam.demo-caregiver.email:familia@alivia.com}") String email,
                                    @Value("${alivia.iam.demo-caregiver.password:Alivia#Familia2026}") String password) {
        this.userRepository = userRepository;
        this.hashingService = hashingService;
        this.externalProfilesService = externalProfilesService;
        this.clock = clock;
        this.email = email;
        this.password = password;
    }

    @Order(1)
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        var emailAddress = new EmailAddress(email);
        if (userRepository.existsByEmail(emailAddress)) {
            return;
        }
        var user = new User(emailAddress, new PasswordHash(hashingService.encode(password)),
                AccessRole.CAREGIVER, LocalDateTime.now(clock));
        user.verifyEmail();
        user = userRepository.save(user);
        var profileData = new ProfileData("Familia", "Demo", "+51987654321", null, null,
                "70000001", LocalDate.of(1990, 1, 1), null, null);
        Long profileId = externalProfilesService.createProfile(user.getId(), email, AccessRole.CAREGIVER, profileData);
        user.assignProfile(profileId);
        log.info("Seeded demo caregiver account {}", user.getAccountId());
    }
}
