package com.resolum.alivia.business.application.internal.eventhandlers;

import com.resolum.alivia.business.application.internal.outboundservices.acl.ExternalIamService;
import com.resolum.alivia.business.application.internal.outboundservices.acl.ExternalProfilesService;
import com.resolum.alivia.business.domain.model.aggregates.Administrator;
import com.resolum.alivia.business.domain.model.aggregates.Business;
import com.resolum.alivia.business.domain.repositories.AdministratorRepository;
import com.resolum.alivia.business.domain.repositories.BusinessRepository;
import com.resolum.alivia.shared.domain.model.valueobjects.UserId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.LocalDate;

/**
 * Gives the preloaded super admin account an Administrator record and the business it manages, so
 * GET /administrators/by-user/{userId} and GET /businesses/by-administrator/{administratorId} resolve
 * right after signing in. Each step is skipped when it already exists.
 */
@Slf4j
@Component
public class SuperAdminBusinessInitializer {

    private static final String PHONE = "51987654300";

    private final ExternalIamService externalIamService;
    private final ExternalProfilesService externalProfilesService;
    private final AdministratorRepository administratorRepository;
    private final BusinessRepository businessRepository;
    private final String email;

    public SuperAdminBusinessInitializer(ExternalIamService externalIamService,
                                         ExternalProfilesService externalProfilesService,
                                         AdministratorRepository administratorRepository,
                                         BusinessRepository businessRepository,
                                         @Value("${alivia.iam.super-admin.email}") String email) {
        this.externalIamService = externalIamService;
        this.externalProfilesService = externalProfilesService;
        this.administratorRepository = administratorRepository;
        this.businessRepository = businessRepository;
        this.email = email;
    }

    // Runs after SuperAdminInitializer (@Order(0)) has saved the account.
    @Order(1)
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void initialize() {
        try {
            seed();
        } catch (RuntimeException exception) {
            // A clash with existing data (e.g. RUC or business name taken) must not stop the application.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            log.warn("Could not seed the super admin business: {}", exception.getMessage());
        }
    }

    private void seed() {
        var userId = externalIamService.findUserIdByEmail(email).orElse(null);
        if (userId == null) {
            return;
        }
        var administrator = administratorRepository.findByUserId(new UserId(userId))
                .orElseGet(() -> createAdministrator(userId));
        if (businessRepository.existsByAdministratorId(administrator.getId())) {
            return;
        }
        var businessProfileId = externalProfilesService.createBusinessProfile(null, null,
                "Alivia", "Alivia Servicios de Asistencia S.A.C.", 20601234567L,
                "Monitoreo y asistencia a adultos mayores",
                "Central de monitoreo y asistencia remota para adultos mayores.",
                "contacto@alivia.com", PHONE,
                "Av. El Derby 250, Santiago de Surco, Lima", -12.109722, -76.974444,
                "ChIJw8gA1j_JBZERSF7Yf_Q8lJc",
                null, "soporte@alivia.com", PHONE, PHONE, "Cuidamos a quien más quieres");
        var business = businessRepository.save(new Business(businessProfileId, administrator));
        log.info("Seeded business {} for super admin administrator {}", business.getId(), administrator.getId());
    }

    private Administrator createAdministrator(Long userId) {
        var staffProfileId = externalProfilesService.createStaffProfile(userId, email, null, null,
                "Super", "Admin", "70000000", LocalDate.of(1990, 1, 1), PHONE);
        var administrator = administratorRepository.save(new Administrator(new UserId(userId), staffProfileId, null));
        log.info("Seeded administrator {} for super admin account {}", administrator.getId(), userId);
        return administrator;
    }
}
