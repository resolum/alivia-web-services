package com.resolum.alivia.business;

import com.resolum.alivia.business.application.internal.eventhandlers.SuperAdminBusinessInitializer;
import com.resolum.alivia.business.application.internal.outboundservices.acl.ExternalIamService;
import com.resolum.alivia.business.application.internal.outboundservices.acl.ExternalProfilesService;
import com.resolum.alivia.business.domain.model.aggregates.Administrator;
import com.resolum.alivia.business.domain.model.aggregates.Business;
import com.resolum.alivia.business.domain.repositories.AdministratorRepository;
import com.resolum.alivia.business.domain.repositories.BusinessRepository;
import com.resolum.alivia.shared.domain.model.valueobjects.BusinessProfileId;
import com.resolum.alivia.shared.domain.model.valueobjects.StaffProfileId;
import com.resolum.alivia.shared.domain.model.valueobjects.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SuperAdminBusinessInitializerTest {

    private static final String EMAIL = "superadmin@alivia.com";

    @Mock private ExternalIamService externalIamService;
    @Mock private ExternalProfilesService externalProfilesService;
    @Mock private AdministratorRepository administratorRepository;
    @Mock private BusinessRepository businessRepository;

    private SuperAdminBusinessInitializer initializer;

    @BeforeEach
    void setUp() {
        initializer = new SuperAdminBusinessInitializer(externalIamService, externalProfilesService,
                administratorRepository, businessRepository, EMAIL);
    }

    private static Administrator administrator(Long id) {
        var administrator = new Administrator(new UserId(1L), new StaffProfileId(10L), null);
        ReflectionTestUtils.setField(administrator, "id", id);
        return administrator;
    }

    @Test
    void doesNothingWhenSuperAdminAccountIsMissing() {
        when(externalIamService.findUserIdByEmail(EMAIL)).thenReturn(Optional.empty());

        initializer.initialize();

        verifyNoInteractions(administratorRepository, businessRepository, externalProfilesService);
    }

    @Test
    void createsAdministratorAndBusinessLinkedToSuperAdmin() {
        when(externalIamService.findUserIdByEmail(EMAIL)).thenReturn(Optional.of(1L));
        when(administratorRepository.findByUserId(new UserId(1L))).thenReturn(Optional.empty());
        when(externalProfilesService.createStaffProfile(eq(1L), eq(EMAIL), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new StaffProfileId(10L));
        when(administratorRepository.save(any(Administrator.class))).thenAnswer(invocation -> {
            Administrator saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 5L);
            return saved;
        });
        when(businessRepository.existsByAdministratorId(5L)).thenReturn(false);
        when(externalProfilesService.createBusinessProfile(any(), any(), any(), any(), anyLong(), any(), any(), any(),
                any(), any(), anyDouble(), anyDouble(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new BusinessProfileId(50L));
        when(businessRepository.save(any(Business.class))).thenAnswer(invocation -> invocation.getArgument(0));

        initializer.initialize();

        var captor = ArgumentCaptor.forClass(Business.class);
        verify(businessRepository).save(captor.capture());
        assertThat(captor.getValue().getBusinessProfileId()).isEqualTo(new BusinessProfileId(50L));
        assertThat(captor.getValue().getAdministrator().getId()).isEqualTo(5L);
        assertThat(captor.getValue().getAdministrator().getUserId()).isEqualTo(new UserId(1L));
    }

    @Test
    void skipsBusinessWhenAdministratorAlreadyHasOne() {
        when(externalIamService.findUserIdByEmail(EMAIL)).thenReturn(Optional.of(1L));
        when(administratorRepository.findByUserId(new UserId(1L))).thenReturn(Optional.of(administrator(5L)));
        when(businessRepository.existsByAdministratorId(5L)).thenReturn(true);

        initializer.initialize();

        verify(administratorRepository, never()).save(any());
        verify(businessRepository, never()).save(any());
        verifyNoInteractions(externalProfilesService);
    }
}
