package com.geopslabs.geops.reservation.application.services;

import com.geopslabs.geops.reservation.domain.events.ReservationCreated;
import com.geopslabs.geops.reservation.domain.events.ReservationRedeemed;
import com.geopslabs.geops.reservation.domain.models.OfferSnapshot;
import com.geopslabs.geops.reservation.domain.models.Reservation;
import com.geopslabs.geops.reservation.domain.models.ReservationCode;
import com.geopslabs.geops.reservation.domain.models.ReservationStatus;
import com.geopslabs.geops.reservation.domain.models.commands.CreateReservationCommand;
import com.geopslabs.geops.reservation.domain.models.commands.RedeemReservationCommand;
import com.geopslabs.geops.reservation.domain.models.exceptions.ActiveReservationAlreadyExistsException;
import com.geopslabs.geops.reservation.domain.models.exceptions.CatalogUnavailableException;
import com.geopslabs.geops.reservation.domain.models.exceptions.OfferAlreadyRedeemedException;
import com.geopslabs.geops.reservation.domain.models.exceptions.OfferAlreadyReportedException;
import com.geopslabs.geops.reservation.domain.models.exceptions.OfferNotAvailableException;
import com.geopslabs.geops.reservation.domain.models.exceptions.OfferNotFoundException;
import com.geopslabs.geops.reservation.domain.models.exceptions.OfferWithdrawnException;
import com.geopslabs.geops.reservation.domain.models.exceptions.ReservationAccessDeniedException;
import com.geopslabs.geops.reservation.domain.models.exceptions.ReservationAlreadyRedeemedException;
import com.geopslabs.geops.reservation.domain.models.exceptions.ReservationExpiredException;
import com.geopslabs.geops.reservation.domain.models.exceptions.ReservationNotFoundException;
import com.geopslabs.geops.reservation.domain.models.exceptions.ReservationReportedException;
import com.geopslabs.geops.reservation.domain.ports.OfferCatalogPort;
import com.geopslabs.geops.reservation.domain.ports.OutboxPort;
import com.geopslabs.geops.reservation.domain.ports.ReservationRepositoryPort;
import com.geopslabs.geops.reservation.shared.domain.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReservationCommandServiceTest {
    private static final Instant NOW = Instant.parse("2026-10-08T13:05:00Z");
    private static final long SEED = 208L;
    private static final Long CONSUMER_ID = 2001L;
    private static final Long OFFER_ID = 1052L;
    private static final Long BUSINESS_ID = 301L;
    private static final Long OTHER_BUSINESS_ID = 302L;
    private static final String CODE = "K7P3XM9Q";
    private static final Long RESERVATION_ID = 15L;
    private static final String TITLE = "Menú ejecutivo a mitad de precio";
    private static final LocalDate VALID_TO = LocalDate.parse("2026-10-14");
    private static final LocalDateTime END_OF_VALID_TO_IN_LIMA = LocalDateTime.parse("2026-10-15T04:59:59");
    private static final LocalDate LIMA_TODAY = LocalDate.parse("2026-10-08");
    private static final LocalDate LIMA_YESTERDAY = LocalDate.parse("2026-10-07");
    private static final Instant LIMA_LATE_NIGHT = Instant.parse("2026-10-09T03:30:00Z");
    private static final ReservationCode EXISTING_CODE = new ReservationCode("K7P3XM9Q");
    private static final CreateReservationCommand COMMAND = new CreateReservationCommand(CONSUMER_ID, OFFER_ID);

    @Mock
    private ReservationRepositoryPort reservationRepository;
    @Mock
    private OfferCatalogPort offerCatalog;
    @Mock
    private OutboxPort outbox;

    private ReservationCommandService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(NOW);
    }

    @Test
    void createsActiveReservationWithTitleAndBusinessOfTheOffer() {
        givenOfferValidTo(VALID_TO);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        var result = service.create(COMMAND);

        var reservation = result.reservation();
        assertThat(result.created()).isTrue();
        assertThat(reservation.getId()).isEqualTo(RESERVATION_ID);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.ACTIVE);
        assertThat(reservation.getConsumerId()).isEqualTo(CONSUMER_ID);
        assertThat(reservation.getBusinessId()).isEqualTo(BUSINESS_ID);
        assertThat(reservation.getOfferTitle()).isEqualTo(TITLE);
        assertThat(reservation.getReservedAt()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        assertThat(reservation.getRedeemedAt()).isNull();
        assertThat(ReservationCode.isWellFormed(reservation.getCode().value())).isTrue();
    }

    @Test
    void expiresAtTheEndOfTheLastValidDayInLima() {
        givenOfferValidTo(VALID_TO);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        var result = service.create(COMMAND);

        assertThat(result.reservation().getExpiresAt()).isEqualTo(END_OF_VALID_TO_IN_LIMA);
    }

    @Test
    void acceptsAnOfferThatEndsTodayInLima() {
        givenOfferValidTo(LIMA_TODAY);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        assertThat(service.create(COMMAND).created()).isTrue();
    }

    @Test
    void rejectsAnOfferThatEndedYesterdayInLimaWithoutSaving() {
        givenOfferValidTo(LIMA_YESTERDAY);

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(OfferNotAvailableException.class);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void usesTheLimaDateEvenWhenUtcIsAlreadyTheNextDay() {
        service = serviceAt(LIMA_LATE_NIGHT);
        givenOfferValidTo(LIMA_TODAY);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        assertThat(service.create(COMMAND).created()).isTrue();
    }

    @Test
    void propagatesOfferNotFound() {
        when(offerCatalog.findValidOffer(OFFER_ID)).thenThrow(new OfferNotFoundException(OFFER_ID));

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(OfferNotFoundException.class);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void propagatesCatalogUnavailable() {
        when(offerCatalog.findValidOffer(OFFER_ID)).thenThrow(new CatalogUnavailableException());

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(CatalogUnavailableException.class);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void refusesAnOfferTheConsumerAlreadyRedeemedWithoutAskingTheCatalog() {
        when(reservationRepository.hasRedeemed(CONSUMER_ID, OFFER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(OfferAlreadyRedeemedException.class);
        verifyNoInteractions(offerCatalog);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void refusesAnOfferTheConsumerReportedWithoutAskingTheCatalog() {
        when(reservationRepository.hasReported(CONSUMER_ID, OFFER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(OfferAlreadyReportedException.class);
        verifyNoInteractions(offerCatalog);
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void returnsTheActiveReservationEvenIfAnEarlierOneWasRedeemed() {
        var existing = storedReservation();
        when(reservationRepository.findActiveByConsumerAndOffer(CONSUMER_ID, OFFER_ID))
                .thenReturn(Optional.of(existing));

        assertThat(service.create(COMMAND).reservation()).isSameAs(existing);
        verify(reservationRepository, never()).hasRedeemed(any(), any());
    }

    @Test
    void returnsTheActiveReservationWithoutGeneratingACode() {
        var existing = storedReservation();
        when(reservationRepository.findActiveByConsumerAndOffer(CONSUMER_ID, OFFER_ID))
                .thenReturn(Optional.of(existing));

        var result = service.create(COMMAND);

        assertThat(result.created()).isFalse();
        assertThat(result.reservation()).isSameAs(existing);
        verify(reservationRepository, never()).existsByCode(anyString());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void returnsTheActiveReservationWithoutAskingTheCatalog() {
        var existing = storedReservation();
        when(reservationRepository.findActiveByConsumerAndOffer(CONSUMER_ID, OFFER_ID))
                .thenReturn(Optional.of(existing));

        var result = service.create(COMMAND);

        assertThat(result.reservation()).isSameAs(existing);
        verifyNoInteractions(offerCatalog);
    }

    @Test
    void retriesTheCodeWhileItIsTaken() {
        givenOfferValidTo(VALID_TO);
        when(reservationRepository.existsByCode(anyString())).thenReturn(true, true, false);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        service.create(COMMAND);

        var codes = ArgumentCaptor.forClass(String.class);
        verify(reservationRepository, times(3)).existsByCode(codes.capture());
        var saved = ArgumentCaptor.forClass(Reservation.class);
        verify(reservationRepository).save(saved.capture());
        assertThat(saved.getValue().getCode().value()).isEqualTo(codes.getAllValues().get(2));
    }

    @Test
    void givesUpAfterTheMaximumNumberOfCodeAttempts() {
        givenOfferValidTo(VALID_TO);
        when(reservationRepository.existsByCode(anyString())).thenReturn(true);

        assertThatThrownBy(() -> service.create(COMMAND)).isInstanceOf(IllegalStateException.class);
        verify(reservationRepository, times(ReservationCommandService.MAX_CODE_ATTEMPTS)).existsByCode(anyString());
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void returnsTheReservationOfAConcurrentRequestWhenTheIndexRejectsTheInsert() {
        givenOfferValidTo(VALID_TO);
        var concurrent = storedReservation();
        when(reservationRepository.findActiveByConsumerAndOffer(CONSUMER_ID, OFFER_ID))
                .thenReturn(Optional.empty(), Optional.of(concurrent));
        when(reservationRepository.save(any()))
                .thenThrow(new ActiveReservationAlreadyExistsException(CONSUMER_ID, OFFER_ID));

        var result = service.create(COMMAND);

        assertThat(result.created()).isFalse();
        assertThat(result.reservation()).isSameAs(concurrent);
        verify(outbox, never()).append(any());
    }

    @Test
    void storesReservationCreatedWithTheOfferForTheMetricsOfTheCampaign() {
        givenOfferValidTo(VALID_TO);
        when(reservationRepository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        service.create(COMMAND);

        var event = ArgumentCaptor.forClass(ReservationCreated.class);
        verify(outbox).append(event.capture());
        assertThat(event.getValue().eventType()).isEqualTo("ReservationCreated");
        assertThat(event.getValue().aggregateId()).isEqualTo(RESERVATION_ID);
        assertThat(event.getValue().occurredAt()).isEqualTo(NOW);
        assertThat(event.getValue().payload()).isEqualTo(new ReservationCreated.Payload(RESERVATION_ID, CONSUMER_ID,
                BUSINESS_ID, OFFER_ID, NOW, END_OF_VALID_TO_IN_LIMA.toInstant(ZoneOffset.UTC)));
    }

    @Test
    void aReusedReservationPublishesNothing() {
        when(reservationRepository.findActiveByConsumerAndOffer(CONSUMER_ID, OFFER_ID))
                .thenReturn(Optional.of(storedReservation()));

        service.create(COMMAND);

        verify(outbox, never()).append(any());
    }

    @Test
    void redeemsWhenTheConditionalUpdateChangesOneRowAndStoresTheEvent() {
        var now = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        var redeemed = storedReservation(ReservationStatus.REDEEMED, END_OF_VALID_TO_IN_LIMA, now);
        when(reservationRepository.redeemIfActive(CODE, BUSINESS_ID, now)).thenReturn(1);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(redeemed));

        var result = service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID));

        assertThat(result.getStatus()).isEqualTo(ReservationStatus.REDEEMED);
        assertThat(result.getRedeemedAt()).isEqualTo(now);
        var event = ArgumentCaptor.forClass(ReservationRedeemed.class);
        verify(outbox).append(event.capture());
        assertThat(event.getValue().eventId()).isNotNull();
        assertThat(event.getValue().eventType()).isEqualTo("ReservationRedeemed");
        assertThat(event.getValue().aggregateId()).isEqualTo(RESERVATION_ID);
        assertThat(event.getValue().occurredAt()).isEqualTo(NOW);
        assertThat(event.getValue().payload()).isEqualTo(new ReservationRedeemed.Payload(RESERVATION_ID, CONSUMER_ID,
                BUSINESS_ID, OFFER_ID, NOW));
    }

    @Test
    void rejectsAWithdrawnOfferWithoutRedeemingIt() {
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(storedReservation()));
        when(offerCatalog.findValidOffer(OFFER_ID)).thenThrow(new OfferNotAvailableException(OFFER_ID));

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID)))
                .isInstanceOf(OfferWithdrawnException.class);
        verify(reservationRepository, never()).redeemIfActive(any(), any(), any());
        verify(outbox, never()).append(any());
    }

    @Test
    void rejectsAnOfferCatalogDoesNotKnowAsWithdrawn() {
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(storedReservation()));
        when(offerCatalog.findValidOffer(OFFER_ID)).thenThrow(new OfferNotFoundException(OFFER_ID));

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID)))
                .isInstanceOf(OfferWithdrawnException.class);
        verify(reservationRepository, never()).redeemIfActive(any(), any(), any());
    }

    @Test
    void redeemsWhenCatalogDoesNotAnswer() {
        var now = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        var redeemed = storedReservation(ReservationStatus.REDEEMED, END_OF_VALID_TO_IN_LIMA, now);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(storedReservation()), Optional.of(redeemed));
        when(offerCatalog.findValidOffer(OFFER_ID)).thenThrow(new CatalogUnavailableException());
        when(reservationRepository.redeemIfActive(CODE, BUSINESS_ID, now)).thenReturn(1);

        var result = service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID));

        assertThat(result.getStatus()).isEqualTo(ReservationStatus.REDEEMED);
        verify(outbox).append(any(ReservationRedeemed.class));
    }

    @Test
    void doesNotAskCatalogAboutACodeOfAnotherBusiness() {
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(storedReservation()));
        when(reservationRepository.redeemIfActive(eq(CODE), eq(OTHER_BUSINESS_ID), any())).thenReturn(0);

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, OTHER_BUSINESS_ID)))
                .isInstanceOf(ReservationAccessDeniedException.class);
        verifyNoInteractions(offerCatalog);
    }

    @Test
    void normalizesTheCodeBeforeTheUpdate() {
        when(reservationRepository.redeemIfActive(eq(CODE), eq(BUSINESS_ID), any())).thenReturn(0);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(" k7p3 xm9q ", BUSINESS_ID)))
                .isInstanceOf(ReservationNotFoundException.class);
    }

    @Test
    void rejectsAnUnknownCodeWithoutStoringAnEvent() {
        when(reservationRepository.redeemIfActive(eq(CODE), eq(BUSINESS_ID), any())).thenReturn(0);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID)))
                .isInstanceOf(ReservationNotFoundException.class);
        verify(outbox, never()).append(any());
    }

    @ParameterizedTest
    @MethodSource("rejectedReservations")
    void explainsWhyTheUpdateChangedNoRowWithoutStoringAnEvent(Long businessId, Reservation stored,
                                                              Class<? extends DomainException> expected) {
        when(reservationRepository.redeemIfActive(eq(CODE), eq(businessId), any())).thenReturn(0);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, businessId)))
                .isInstanceOf(expected);
        verify(outbox, never()).append(any());
    }

    @Test
    void theSecondRedemptionCarriesTheDateOfTheFirst() {
        var firstRedemption = LocalDateTime.parse("2026-10-08T12:00:00");
        when(reservationRepository.redeemIfActive(eq(CODE), eq(BUSINESS_ID), any())).thenReturn(0);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(
                storedReservation(ReservationStatus.REDEEMED, END_OF_VALID_TO_IN_LIMA, firstRedemption)));

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID)))
                .isInstanceOfSatisfying(ReservationAlreadyRedeemedException.class,
                        exception -> assertThat(exception.getRedeemedAt()).isEqualTo(firstRedemption));
    }

    @Test
    void failsLoudlyWhenNoRuleExplainsAnUnchangedRow() {
        when(reservationRepository.redeemIfActive(eq(CODE), eq(BUSINESS_ID), any())).thenReturn(0);
        when(reservationRepository.findByCode(CODE)).thenReturn(Optional.of(
                storedReservation(ReservationStatus.ACTIVE, END_OF_VALID_TO_IN_LIMA, null)));

        assertThatThrownBy(() -> service.redeem(new RedeemReservationCommand(CODE, BUSINESS_ID)))
                .isInstanceOf(IllegalStateException.class);
        verify(outbox, never()).append(any());
    }

    static Stream<Arguments> rejectedReservations() {
        var past = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC).minusMinutes(1);
        return Stream.of(
                Arguments.of(OTHER_BUSINESS_ID, storedReservation(ReservationStatus.ACTIVE, END_OF_VALID_TO_IN_LIMA,
                        null), ReservationAccessDeniedException.class),
                Arguments.of(BUSINESS_ID, storedReservation(ReservationStatus.REDEEMED, END_OF_VALID_TO_IN_LIMA,
                        past), ReservationAlreadyRedeemedException.class),
                Arguments.of(BUSINESS_ID, storedReservation(ReservationStatus.REPORTED, END_OF_VALID_TO_IN_LIMA,
                        null), ReservationReportedException.class),
                Arguments.of(BUSINESS_ID, storedReservation(ReservationStatus.ACTIVE, past, null),
                        ReservationExpiredException.class));
    }

    private ReservationCommandService serviceAt(Instant instant) {
        return new ReservationCommandService(reservationRepository, offerCatalog, outbox,
                Clock.fixed(instant, ZoneOffset.UTC),
                new Random(SEED), TransactionOperations.withoutTransaction());
    }

    private void givenOfferValidTo(LocalDate validTo) {
        when(offerCatalog.findValidOffer(OFFER_ID)).thenReturn(new OfferSnapshot(OFFER_ID, BUSINESS_ID, TITLE, validTo));
    }

    private static Reservation withId(Reservation reservation) {
        return new Reservation(RESERVATION_ID, reservation.getCode(), reservation.getConsumerId(),
                reservation.getOfferId(), reservation.getBusinessId(), reservation.getOfferTitle(),
                reservation.getReservedAt(), reservation.getExpiresAt(), reservation.getRedeemedAt(),
                reservation.getStatus());
    }

    private static Reservation storedReservation() {
        return storedReservation(ReservationStatus.ACTIVE, END_OF_VALID_TO_IN_LIMA, null);
    }

    private static Reservation storedReservation(ReservationStatus status, LocalDateTime expiresAt,
                                                 LocalDateTime redeemedAt) {
        return new Reservation(RESERVATION_ID, EXISTING_CODE, CONSUMER_ID, OFFER_ID, BUSINESS_ID, TITLE,
                LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), expiresAt, redeemedAt, status);
    }
}
