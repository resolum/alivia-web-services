package com.resolum.alivia.iam;

import com.resolum.alivia.iam.application.internal.eventhandlers.DemoCaregiverInitializer;
import com.resolum.alivia.iam.application.internal.outboundservices.acl.ExternalProfilesService;
import com.resolum.alivia.iam.application.internal.outboundservices.hashing.HashingService;
import com.resolum.alivia.iam.domain.model.aggregates.User;
import com.resolum.alivia.iam.domain.model.valueobjects.AccessRole;
import com.resolum.alivia.iam.domain.model.valueobjects.UserStatus;
import com.resolum.alivia.iam.domain.repositories.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DemoCaregiverInitializerTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final HashingService hashingService = mock(HashingService.class);
    private final ExternalProfilesService profilesService = mock(ExternalProfilesService.class);
    private final DemoCaregiverInitializer initializer = new DemoCaregiverInitializer(
            userRepository, hashingService, profilesService, Clock.systemUTC(), "familia@alivia.com", "secret");

    @Test
    void createsVerifiedCaregiverWithProfileWhenMissing() {
        when(hashingService.encode("secret")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(profilesService.createProfile(any(), eq("familia@alivia.com"), eq(AccessRole.CAREGIVER), any()))
                .thenReturn(5L);

        initializer.initialize();

        var captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        var user = captor.getValue();
        assertEquals(AccessRole.CAREGIVER, user.getAccessRole());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertEquals(5L, user.getProfileId());
    }

    @Test
    void skipsWhenEmailAlreadyRegistered() {
        when(userRepository.existsByEmail(any())).thenReturn(true);

        initializer.initialize();

        verify(userRepository, never()).save(any());
        verifyNoInteractions(profilesService);
    }
}
