package com.beautethatlasts.salon.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.beautethatlasts.salon.model.Appointment;
import com.beautethatlasts.salon.model.AppointmentStatus;
import com.beautethatlasts.salon.model.Feedback;
import com.beautethatlasts.salon.model.InventoryItem;
import com.beautethatlasts.salon.model.InventoryMovement;
import com.beautethatlasts.salon.model.InventoryMovementType;
import com.beautethatlasts.salon.model.Payment;
import com.beautethatlasts.salon.model.PaymentStatus;
import com.beautethatlasts.salon.model.SalonService;
import com.beautethatlasts.salon.model.ServiceRecord;
import com.beautethatlasts.salon.model.StaffRequest;
import com.beautethatlasts.salon.model.StaffRequestStatus;
import com.beautethatlasts.salon.repository.AppointmentRepository;
import com.beautethatlasts.salon.repository.FeedbackRepository;
import com.beautethatlasts.salon.repository.InventoryItemRepository;
import com.beautethatlasts.salon.repository.InventoryMovementRepository;
import com.beautethatlasts.salon.repository.PaymentRepository;
import com.beautethatlasts.salon.repository.SalonServiceRepository;
import com.beautethatlasts.salon.repository.ServiceRecordRepository;
import com.beautethatlasts.salon.repository.StaffRequestRepository;

@Service
public class SalonOperationsService {

    private final AppointmentRepository appointmentRepository;
    private final FeedbackRepository feedbackRepository;
    private final InventoryItemRepository inventoryRepository;
    private final InventoryMovementRepository inventoryMovementRepository;
    private final PaymentRepository paymentRepository;
    private final SalonServiceRepository serviceRepository;
    private final ServiceRecordRepository serviceRecordRepository;
    private final StaffRequestRepository staffRequestRepository;
    private final AuditTrailService auditTrail;

    public SalonOperationsService(
            AppointmentRepository appointmentRepository,
            FeedbackRepository feedbackRepository,
            InventoryItemRepository inventoryRepository,
            InventoryMovementRepository inventoryMovementRepository,
            PaymentRepository paymentRepository,
            SalonServiceRepository serviceRepository,
            ServiceRecordRepository serviceRecordRepository,
            StaffRequestRepository staffRequestRepository,
            AuditTrailService auditTrail) {
        this.appointmentRepository = appointmentRepository;
        this.feedbackRepository = feedbackRepository;
        this.inventoryRepository = inventoryRepository;
        this.inventoryMovementRepository = inventoryMovementRepository;
        this.paymentRepository = paymentRepository;
        this.serviceRepository = serviceRepository;
        this.serviceRecordRepository = serviceRecordRepository;
        this.staffRequestRepository = staffRequestRepository;
        this.auditTrail = auditTrail;
    }

    @Transactional(readOnly = true)
    public List<SalonService> getServices() {
        return serviceRepository.findAllByActiveTrueOrderByNameAsc();
    }

    @Transactional
    public SalonService addService(String code, String name, BigDecimal price, String description,
            int durationMinutes, String actor, String actorType) {
        validateActor(actor, actorType);
        validateService(name, price, description, durationMinutes);
        if (code == null || code.isBlank() || serviceRepository.existsByCode(code.trim())) {
            throw new IllegalArgumentException("Service code is required and must be unique.");
        }
        SalonService saved = serviceRepository.save(
                new SalonService(code.trim(), name.trim(), price, description.trim(), durationMinutes));
        auditTrail.record(actor, actorType, "CREATE", "SALON_SERVICE", saved.getId(), null,
                serviceState(saved));
        return saved;
    }

    @Transactional
    public SalonService updateService(Long id, String name, BigDecimal price, String description,
            int durationMinutes, String actor, String actorType) {
        validateActor(actor, actorType);
        validateService(name, price, description, durationMinutes);
        SalonService service = serviceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Service not found."));
        Map<String, ?> before = serviceState(service);
        service.updateDetails(name.trim(), price, description.trim(), durationMinutes);
        SalonService saved = serviceRepository.save(service);
        auditTrail.record(actor, actorType, "UPDATE", "SALON_SERVICE", saved.getId(), before,
                serviceState(saved));
        return saved;
    }

    @Transactional
    public void archiveService(Long id, String actor, String actorType) {
        validateActor(actor, actorType);
        SalonService service = serviceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Service not found."));
        Map<String, ?> before = serviceState(service);
        service.archive();
        serviceRepository.save(service);
        auditTrail.record(actor, actorType, "ARCHIVE", "SALON_SERVICE", id, before,
                serviceState(service));
    }

    @Transactional(readOnly = true)
    public List<InventoryItem> getInventory() {
        return inventoryRepository.findAll();
    }

    @Transactional
    public InventoryItem addInventoryItem(String sku, String name, String unit,
            int startingQuantity, int reorderLevel, String actor, String actorType) {
        validateActor(actor, actorType);
        if (sku == null || sku.isBlank() || name == null || name.isBlank()
                || unit == null || unit.isBlank() || startingQuantity < 0 || reorderLevel < 0) {
            throw new IllegalArgumentException("Enter valid inventory item details.");
        }
        if (inventoryRepository.existsBySku(sku.trim())) {
            throw new IllegalArgumentException("An inventory item already uses that SKU.");
        }
        InventoryItem item = inventoryRepository.save(new InventoryItem(
                sku.trim(), name.trim(), unit.trim(), 0, reorderLevel));
        if (startingQuantity > 0) {
            item.adjustQuantity(startingQuantity);
            inventoryMovementRepository.save(new InventoryMovement(item, InventoryMovementType.RECEIVED,
                    startingQuantity, "Opening stock", actor));
        }
        InventoryItem saved = inventoryRepository.save(item);
        auditTrail.record(actor, actorType, "CREATE", "INVENTORY_ITEM", saved.getId(), null,
                inventoryState(saved));
        return saved;
    }

    @Transactional
    public InventoryItem updateInventoryItem(Long id, String name, String unit, int reorderLevel,
            String actor, String actorType) {
        validateActor(actor, actorType);
        if (name == null || name.isBlank() || unit == null || unit.isBlank() || reorderLevel < 0) {
            throw new IllegalArgumentException("Enter valid inventory item details.");
        }
        InventoryItem item = inventoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Inventory item not found."));
        Map<String, ?> before = inventoryState(item);
        item.updateDetails(name.trim(), unit.trim(), reorderLevel);
        InventoryItem saved = inventoryRepository.save(item);
        auditTrail.record(actor, actorType, "UPDATE", "INVENTORY_ITEM", saved.getId(), before,
                inventoryState(saved));
        return saved;
    }

    @Transactional
    public InventoryItem adjustInventory(Long id, int delta, String reason, String actor, String actorType) {
        validateActor(actor, actorType);
        if (delta == 0 || reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A non-zero quantity change and reason are required.");
        }
        InventoryItem item = inventoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Inventory item not found."));
        Map<String, ?> before = inventoryState(item);
        item.adjustQuantity(delta);
        InventoryMovementType type = delta > 0 ? InventoryMovementType.RECEIVED : InventoryMovementType.USED;
        inventoryMovementRepository.save(new InventoryMovement(item, type, delta, reason.trim(), actor));
        InventoryItem saved = inventoryRepository.save(item);
        auditTrail.record(actor, actorType, "ADJUST_STOCK", "INVENTORY_ITEM", saved.getId(), before,
                inventoryState(saved));
        return saved;
    }

    @Transactional
    public StaffRequest requestStaffAccess(String fullName, String email, String requestedRole,
            String phone, String employeeId, String branch) {
        if (fullName == null || fullName.isBlank() || email == null || email.isBlank()
                || requestedRole == null || requestedRole.isBlank()) {
            throw new IllegalArgumentException("Name, email, and requested role are required.");
        }
        StaffRequest saved = staffRequestRepository.save(new StaffRequest(
                fullName.trim(), email.trim().toLowerCase(java.util.Locale.ROOT),
                requestedRole.trim(), phone, employeeId, branch));
        auditTrail.record("guest", "GUEST", "CREATE", "STAFF_REQUEST", saved.getId(), null,
                staffRequestState(saved));
        return saved;
    }

    @Transactional
    public StaffRequest reviewStaffRequest(Long id, StaffRequestStatus status, String actor, String actorType) {
        validateActor(actor, actorType);
        if (status == null || status == StaffRequestStatus.PENDING) {
            throw new IllegalArgumentException("Choose approved or rejected.");
        }
        StaffRequest request = staffRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Staff request not found."));
        Map<String, ?> before = staffRequestState(request);
        request.review(status);
        StaffRequest saved = staffRequestRepository.save(request);
        auditTrail.record(actor, actorType, "REVIEW", "STAFF_REQUEST", saved.getId(), before,
                staffRequestState(saved));
        return saved;
    }

    @Transactional
    public Feedback submitFeedback(String customerName, String email, int rating, String comment) {
        if (rating < 1 || rating > 5 || comment == null || comment.isBlank()) {
            throw new IllegalArgumentException("Feedback requires a rating from 1 to 5 and a comment.");
        }
        Feedback saved = feedbackRepository.save(new Feedback(customerName, email, rating, comment.trim()));
        auditTrail.record("guest", "GUEST", "CREATE", "FEEDBACK", saved.getId(), null,
                Map.of("rating", saved.getRating(), "comment", saved.getComment()));
        return saved;
    }

    @Transactional
    public ServiceRecord saveServiceRecord(Long appointmentId, String notes, String actor, String actorType) {
        validateActor(actor, actorType);
        if (notes == null || notes.isBlank()) {
            throw new IllegalArgumentException("Service notes are required.");
        }
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found."));
        ServiceRecord record = serviceRecordRepository.findByAppointmentId(appointmentId).orElse(null);
        Map<String, ?> before = record == null ? null : Map.of("notes", record.getNotes());
        boolean create = record == null;
        if (create) {
            record = new ServiceRecord(appointment, notes.trim());
        } else {
            record.updateNotes(notes.trim());
        }
        ServiceRecord saved = serviceRecordRepository.save(record);
        auditTrail.record(actor, actorType, create ? "CREATE" : "UPDATE", "SERVICE_RECORD",
                saved.getId(), before, Map.of("appointmentId", appointmentId, "notes", saved.getNotes()));
        return saved;
    }

    @Transactional
    public Payment recordPayment(Long appointmentId, BigDecimal amount, String currency,
            String paymentMethod, String actor, String actorType) {
        validateActor(actor, actorType);
        if (amount == null || amount.signum() <= 0 || currency == null || currency.isBlank()
                || paymentMethod == null || paymentMethod.isBlank()) {
            throw new IllegalArgumentException("Enter a valid payment amount, currency, and method.");
        }
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found."));
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            throw new IllegalArgumentException("Cancelled appointments cannot be paid.");
        }
        Payment payment = paymentRepository.save(new Payment(
                appointment, amount, currency.trim().toUpperCase(java.util.Locale.ROOT), paymentMethod.trim()));
        auditTrail.record(actor, actorType, "CREATE", "PAYMENT", payment.getId(), null,
                paymentState(payment));
        return payment;
    }

    @Transactional
    public Payment updatePaymentStatus(Long id, PaymentStatus status, String providerReference,
            String actor, String actorType) {
        validateActor(actor, actorType);
        if (status == null) {
            throw new IllegalArgumentException("Payment status is required.");
        }
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Payment not found."));
        Map<String, ?> before = paymentState(payment);
        payment.updateStatus(status, providerReference);
        Payment saved = paymentRepository.save(payment);
        auditTrail.record(actor, actorType, "UPDATE_STATUS", "PAYMENT", saved.getId(), before,
                paymentState(saved));
        return saved;
    }

    @Transactional
    public Appointment updateAppointmentStatus(Long id, AppointmentStatus status, String actor, String actorType) {
        validateActor(actor, actorType);
        if (status == null) {
            throw new IllegalArgumentException("Appointment status is required.");
        }
        Appointment appointment = appointmentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Appointment not found."));
        String before = appointment.getStatus().name();
        appointment.updateStatus(status);
        Appointment saved = appointmentRepository.save(appointment);
        auditTrail.record(actor, actorType, "UPDATE_STATUS", "APPOINTMENT", saved.getId(),
                Map.of("status", before), Map.of("status", saved.getStatus().name()));
        return saved;
    }

    private void validateActor(String actor, String actorType) {
        if (actor == null || actor.isBlank() || actorType == null || actorType.isBlank()) {
            throw new IllegalArgumentException("Audit actor and actor type are required.");
        }
    }

    private void validateService(String name, BigDecimal price, String description, int durationMinutes) {
        if (name == null || name.isBlank() || price == null || price.signum() < 0
                || description == null || durationMinutes <= 0) {
            throw new IllegalArgumentException("Enter valid service details.");
        }
    }

    private Map<String, ?> serviceState(SalonService service) {
        return Map.of("code", service.getCode(), "name", service.getName(), "price", service.getPrice(),
                "description", service.getDescription(), "durationMinutes", service.getDurationMinutes(),
                "active", service.isActive());
    }

    private Map<String, ?> inventoryState(InventoryItem item) {
        return Map.of("sku", item.getSku(), "name", item.getName(), "unit", item.getUnit(),
                "quantityOnHand", item.getQuantityOnHand(), "reorderLevel", item.getReorderLevel());
    }

    private Map<String, ?> staffRequestState(StaffRequest request) {
        return Map.of("fullName", request.getFullName(), "email", request.getEmail(),
                "requestedRole", request.getRequestedRole(), "status", request.getStatus().name());
    }

    private Map<String, ?> paymentState(Payment payment) {
        return Map.of("appointmentId", payment.getAppointment().getId(), "amount", payment.getAmount(),
                "currency", payment.getCurrency(), "paymentMethod", payment.getPaymentMethod(),
                "status", payment.getStatus().name());
    }
}
