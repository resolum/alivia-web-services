package com.resolum.alivia.communications.application.internal.commandservices;

import com.resolum.alivia.communications.application.internal.outboundservices.push.PushNotificationSender;
import com.resolum.alivia.communications.domain.exceptions.NotificationNotFound;
import com.resolum.alivia.communications.domain.model.aggregates.Notification;
import com.resolum.alivia.communications.domain.model.aggregates.PushDevice;
import com.resolum.alivia.communications.domain.model.commands.CreateNotificationCommand;
import com.resolum.alivia.communications.domain.model.commands.MarkNotificationAsReadCommand;
import com.resolum.alivia.communications.domain.model.commands.RetryUndeliveredPushNotificationsCommand;
import com.resolum.alivia.communications.domain.model.commands.SendPushNotificationCommand;
import com.resolum.alivia.communications.domain.model.valueobjects.NotificationStatus;
import com.resolum.alivia.communications.domain.model.valueobjects.NotificationType;
import com.resolum.alivia.communications.domain.model.valueobjects.PushPlatform;
import com.resolum.alivia.communications.domain.model.valueobjects.PushStatus;
import com.resolum.alivia.communications.domain.repositories.NotificationRepository;
import com.resolum.alivia.communications.domain.repositories.PushDeviceRepository;
import com.resolum.alivia.communications.domain.services.NotificationCommandService;
import com.resolum.alivia.shared.domain.model.valueobjects.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NotificationCommandServiceImplTest {

    private NotificationRepository notificationRepository;
    private PushDeviceRepository pushDeviceRepository;
    private PushNotificationSender pushSender;
    private NotificationCommandService self;
    private NotificationCommandServiceImpl service;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        pushDeviceRepository = mock(PushDeviceRepository.class);
        pushSender = mock(PushNotificationSender.class);
        self = mock(NotificationCommandService.class);
        service = new NotificationCommandServiceImpl(notificationRepository, pushDeviceRepository, pushSender, self);
    }

    @Test
    void retrySendsEachUndeliveredNotificationThroughTheProxy() {
        Notification first = mock(Notification.class);
        Notification second = mock(Notification.class);
        when(first.getId()).thenReturn(1L);
        when(second.getId()).thenReturn(2L);
        when(notificationRepository.findByPushStatusAndPushAttemptsLessThan(PushStatus.UNDELIVERED, 5))
                .thenReturn(List.of(first, second));
        doThrow(new RuntimeException("boom")).when(self).handle(new SendPushNotificationCommand(1L));

        service.handle(new RetryUndeliveredPushNotificationsCommand(null));

        verify(self).handle(new SendPushNotificationCommand(2L));
    }

    @Test
    void handleCreateNotificationSavesNotification() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CreateNotificationCommand command = new CreateNotificationCommand(
                10L,
                NotificationType.LOW_BATTERY,
                "dev-01",
                "Batería baja",
                "Sensor al 5%"
        );

        service.handle(command);
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void handleSendPushNotificationSendsToDevices() {
        Notification notification = new Notification(
                new UserId(10L),
                NotificationType.LOW_BATTERY,
                "dev-01",
                "Batería baja",
                "Sensor al 5%"
        );
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(notification));
        when(pushDeviceRepository.findByUserId(new UserId(10L))).thenReturn(List.of(
                new PushDevice(new UserId(10L), "token-1", PushPlatform.ANDROID)
        ));
        when(pushSender.sendNotification(any(), any(), any(), any(), any())).thenReturn(true);

        service.handle(new SendPushNotificationCommand(1L));

        assertEquals(PushStatus.SENT, notification.getPushStatus());
        verify(notificationRepository).save(notification);
    }

    @Test
    void handleSendPushNotificationSendsAHelpRequestAsAnUrgentAlert() {
        Notification notification = new Notification(new UserId(10L), NotificationType.HELP_REQUESTED, "edge-1",
                "Solicitud de asistencia", "Tu familiar pidió ayuda desde casa.");
        when(notificationRepository.findById(2L)).thenReturn(Optional.of(notification));
        when(pushDeviceRepository.findByUserId(new UserId(10L))).thenReturn(List.of(
                new PushDevice(new UserId(10L), "token-1", PushPlatform.ANDROID)));
        when(pushSender.sendHighPriorityAlert(any(), any(), any(), any(), any())).thenReturn(true);

        service.handle(new SendPushNotificationCommand(2L));

        assertEquals(PushStatus.SENT, notification.getPushStatus());
        verify(pushSender).sendHighPriorityAlert(any(), any(), any(), any(), any());
    }

    @Test
    void handleMarkNotificationAsReadUpdatesStatus() {
        Notification notification = new Notification(
                new UserId(10L),
                NotificationType.LOW_BATTERY,
                "dev-01",
                "Batería baja",
                "Sensor al 5%"
        );
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(notification));

        service.handle(new MarkNotificationAsReadCommand(1L, 10L));

        assertEquals(NotificationStatus.READ, notification.getStatus());
        assertNotNull(notification.getReadAt());
        verify(notificationRepository).save(notification);
    }
}
