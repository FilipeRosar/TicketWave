package com.projeto.ticket_wave.modules.events.application.service;

import com.projeto.ticket_wave.modules.events.application.dto.CreateEventRequest;
import com.projeto.ticket_wave.modules.events.application.dto.EventReport;
import com.projeto.ticket_wave.modules.events.application.dto.EventResponse;
import com.projeto.ticket_wave.modules.events.application.dto.EventSummaryResponse;
import com.projeto.ticket_wave.modules.events.application.dto.UpdateEventRequest;
import com.projeto.ticket_wave.modules.events.application.mapper.EventMapper;
import com.projeto.ticket_wave.modules.events.domain.entity.Category;
import com.projeto.ticket_wave.modules.events.domain.entity.Event;
import com.projeto.ticket_wave.modules.events.domain.entity.Venue;
import com.projeto.ticket_wave.modules.events.domain.enums.EventStatus;
import com.projeto.ticket_wave.modules.events.domain.search.EventSearchCriteria;
import com.projeto.ticket_wave.modules.events.application.port.CategoryRepository;
import com.projeto.ticket_wave.modules.events.application.port.EventRepository;
import com.projeto.ticket_wave.modules.events.application.port.VenueRepository;
import com.projeto.ticket_wave.modules.identity.domain.entity.User;
import com.projeto.ticket_wave.modules.identity.application.port.CurrentUser;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationAuditService;
import com.projeto.ticket_wave.modules.organizations.application.service.OrganizationOnboardingService;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationAuditAction;
import com.projeto.ticket_wave.modules.organizations.domain.OrganizationPermission;
import com.projeto.ticket_wave.modules.organizations.infrastructure.security.OrganizationAccess;
import com.projeto.ticket_wave.modules.ticketing.infrastructure.persistence.CheckoutBatchRepository;
import com.projeto.ticket_wave.shared.exception.ConflictException;
import com.projeto.ticket_wave.shared.exception.ForbiddenException;
import com.projeto.ticket_wave.shared.exception.NotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

import static com.projeto.ticket_wave.modules.organizations.domain.OrganizationPermission.EDIT_DRAFTS;
import static com.projeto.ticket_wave.modules.organizations.domain.OrganizationPermission.MANAGE_EVENTS;
import static com.projeto.ticket_wave.modules.organizations.domain.OrganizationPermission.READ_EVENTS;

@Service
@RequiredArgsConstructor
@Transactional
public class EventService {
    private final EventRepository eventRepository;

    private final CategoryRepository  categoryRepository;

    private final VenueRepository venueRepository;

    private final EventMapper eventMapper;

    private final SlugService slugService;

    private final CurrentUser currentUser;

    private final OrganizationOnboardingService organizations;
    private final OrganizationAuditService audit;
    private final OrganizationAccess organizationAccess;
    private final CheckoutBatchRepository ticketBatches;

    public EventResponse createEvent(CreateEventRequest request){
        User organizer = currentUser.getCurrentUser();
        UUID organizationId = organizations.eventOrganization(request.organizationId(), organizer.getId());
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new NotFoundException("Categoria não encontrada"));
        Venue venue = venueRepository.findById(request.venueId())
                .orElseThrow(() -> new NotFoundException("Local não encontrado"));

        Event event = eventMapper.toEntity(request);

        event.setCategory(category);

        event.setVenue(venue);

        event.setOrganizer(organizer);
        event.setOrganizationId(organizationId);

        event.setSlug(slugService.generate(request.title()));

        event.setPublished(false);

        event.setFeatured(false);

        event.setEventStatus(EventStatus.DRAFT);

        event.setAvailableTickets(request.capacity());
        event.setTotalViews(0);
        event.setTotalTicketsSold(0);
        event.setTotalFavorites(0);
        event.validateDates();

        return saveAudited(event, OrganizationAuditAction.EVENT_CREATED);
    }

    @Transactional
    public EventResponse updateEvent(UUID id, UpdateEventRequest request){
        Event event = findManagedEvent(id, EDIT_DRAFTS);
        if (event.getEventStatus() != EventStatus.DRAFT) {
            organizationAccess.require(event.getOrganizationId(), currentUser.getCurrentUser().getId(), MANAGE_EVENTS);
        }

        event.requireEditable();
        int previousCapacity = event.getCapacity();
        if (event.isPublishedInCatalog() && request.ticketPrice() != null && request.ticketPrice().signum() > 0
                && request.ticketPrice().compareTo(event.getTicketPrice()) != 0) {
            organizations.requireFinancialApproval(event.getOrganizationId());
        }
        eventMapper.updateEvent(request, event);
        event.validateDates();
        if (request.capacity() != null) {
            event.updateCapacity(previousCapacity);
            if (request.capacity() < ticketBatches.allocated(id)) {
                throw new ConflictException("A capacidade não pode ficar abaixo da quantidade alocada aos lotes.");
            }
        }

        if(request.categoryId() != null){
            Category category = categoryRepository.findById(request.categoryId())
                    .orElseThrow(() -> new NotFoundException("Categoria não encontrada"));
            event.setCategory(category);
        }
        if(request.venueId() != null){
            Venue venue = venueRepository.findById(request.venueId())
                    .orElseThrow(() -> new NotFoundException("Local não encontrado"));
            event.setVenue(venue);
        }
        return saveAudited(event, OrganizationAuditAction.EVENT_UPDATED);
    }
    public EventResponse publishEvent(UUID id) {
        Event event = findManagedEvent(id);
        if (event.isPublishedInCatalog()) return eventMapper.toResponse(event);
        event.publish(LocalDateTime.now(), currentUser.getCurrentUser());
        if (event.getTicketPrice().signum() > 0 || ticketBatches.allocated(id) > 0) {
            organizations.requireFinancialApproval(event.getOrganizationId());
        }
        return saveAudited(event, OrganizationAuditAction.EVENT_PUBLISHED);
    }

    public EventResponse cancelEvent(UUID id) {
        Event event = findManagedEvent(id);
        if (event.getEventStatus() == EventStatus.CANCELLED) return eventMapper.toResponse(event);
        event.cancel();
        return saveAudited(event, OrganizationAuditAction.EVENT_CANCELLED);
    }

    private EventResponse saveAudited(Event event, OrganizationAuditAction action) {
        Event saved = eventRepository.save(event);
        audit.record(saved.getOrganizationId(), action, saved.getId());
        return eventMapper.toResponse(saved);
    }

    public EventResponse findVisibleById(UUID id) {
        return eventMapper.toResponse(findVisibleEvent(id));
    }

    @PreAuthorize("@organizationAccess.allowed(#organizationId, 'READ_REPORTS')")
    public EventReport report(UUID organizationId) {
        UUID userId = currentUser.getCurrentUser().getId();
        return new EventReport(organizationId, eventRepository.report(organizationId, userId));
    }

    @Transactional
    public Page<EventSummaryResponse> findAll(Pageable pageable){
        return eventRepository
                .findPublished(pageable)
                .map(eventMapper::toSummary);
    }

    @Transactional
    public void deleteEvent(UUID id){
        Event event = findManagedEvent(id);
        event.requireDeletable();
        eventRepository.delete(event);
        audit.record(event.getOrganizationId(), OrganizationAuditAction.EVENT_DELETED, event.getId());
    }

    public Page<EventSummaryResponse> findMyEvents(UUID organizationId, Pageable pageable) {
        UUID userId = currentUser.getCurrentUser().getId();
        if (organizationId == null) {
            organizationAccess.requireAny(userId, READ_EVENTS);
        } else {
            organizationAccess.require(organizationId, userId, READ_EVENTS);
        }
        return eventRepository.findManageableByMember(userId, organizationId, pageable)
                .map(eventMapper::toSummary);
    }

    public Page<EventSummaryResponse> searchPublished(EventSearchCriteria search, Pageable pageable) {
        return eventRepository.searchPublished(search, pageable).map(eventMapper::toSummary);
    }

    Event findManagedEvent(UUID id) {
        return findManagedEvent(id, MANAGE_EVENTS);
    }

    private Event findManagedEvent(UUID id, OrganizationPermission permission) {
        return eventRepository.findManagedEvent(id, currentUser.getCurrentUser().getId(), permission)
                .orElseThrow(() -> new ForbiddenException("Você não tem permissão para gerenciar este evento."));
    }

    Event findVisibleEvent(UUID id) {
        return eventRepository.findVisibleEvent(id, currentUser.getCurrentUser().getId())
                .orElseThrow(() -> new NotFoundException("Evento não encontrado"));
    }
}
