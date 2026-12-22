package edu.sst.homerepairservicehub.service;

import edu.sst.homerepairservicehub.dto.RepairRequestCreateRequest;
import edu.sst.homerepairservicehub.dto.RepairRequestResponse;
import edu.sst.homerepairservicehub.entity.Booking;
import edu.sst.homerepairservicehub.entity.Quote;
import edu.sst.homerepairservicehub.entity.QuoteStatus;
import edu.sst.homerepairservicehub.entity.RepairRequest;
import edu.sst.homerepairservicehub.entity.RequestStatus;
import edu.sst.homerepairservicehub.entity.User;
import edu.sst.homerepairservicehub.exception.BadRequestException;
import edu.sst.homerepairservicehub.exception.ConflictException;
import edu.sst.homerepairservicehub.exception.ForbiddenException;
import edu.sst.homerepairservicehub.exception.NotFoundException;
import edu.sst.homerepairservicehub.repository.BookingRepository;
import edu.sst.homerepairservicehub.repository.QuoteRepository;
import edu.sst.homerepairservicehub.repository.RepairRequestRepository;
import edu.sst.homerepairservicehub.repository.UserRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class RepairRequestService {

    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif"
    );

    private final RepairRequestRepository repairRequestRepository;
    private final UserRepository userRepository;
    private final BookingRepository bookingRepository;
    private final QuoteRepository quoteRepository;
    private final Path uploadDir;

    public RepairRequestService(
            RepairRequestRepository repairRequestRepository,
            UserRepository userRepository,
            BookingRepository bookingRepository,
            QuoteRepository quoteRepository,
            @Value("${app.upload.dir:./uploads}") String uploadDir
    ) {
        this.repairRequestRepository = repairRequestRepository;
        this.userRepository = userRepository;
        this.bookingRepository = bookingRepository;
        this.quoteRepository = quoteRepository;
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    @Transactional
    public RepairRequestResponse create(RepairRequestCreateRequest dto, Long customerId) {
        User customer = userRepository.findById(customerId)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + customerId));

        RepairRequest request = new RepairRequest();
        request.setCustomer(customer);
        request.setTitle(dto.title().trim());
        request.setDescription(dto.description().trim());
        request.setCategory(dto.category().trim());
        request.setArea(dto.area().trim());
        request.setExactAddress(dto.exactAddress().trim());
        request.setPreferredDate(dto.preferredDate());
        request.setPhotoUrl(dto.photoUrl() != null && !dto.photoUrl().isBlank() ? dto.photoUrl().trim() : null);
        request.setStatus(RequestStatus.OPEN);

        RepairRequest saved = repairRequestRepository.save(request);
        return toResponse(saved, true);
    }

    @Transactional(readOnly = true)
    public List<RepairRequestResponse> findOpenRequests(String category, String area, Long currentUserId) {
        String normalizedCategory = normalizeFilter(category);
        String normalizedArea = normalizeFilter(area);
        return repairRequestRepository.findByStatusAndFilters(RequestStatus.OPEN, normalizedCategory, normalizedArea)
                .stream()
                .map(req -> toResponse(req, req.getCustomer().getId().equals(currentUserId)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RepairRequestResponse> findMyRequests(Long customerId) {
        return repairRequestRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(req -> toResponse(req, true))
                .toList();
    }

    @Transactional(readOnly = true)
    public RepairRequestResponse findById(Long requestId, Long currentUserId) {
        RepairRequest request = repairRequestRepository.findById(requestId)
                .orElseThrow(() -> new NotFoundException("Repair request not found: " + requestId));
        return toResponse(request, canViewExactAddress(request, currentUserId));
    }

    @Transactional
    public RepairRequestResponse cancel(Long requestId, Long customerId) {
        RepairRequest request = repairRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new NotFoundException("Repair request not found: " + requestId));

        if (!request.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("You can only cancel your own repair request");
        }
        if (request.getStatus() != RequestStatus.OPEN) {
            throw new ConflictException("Only open repair requests can be cancelled");
        }

        request.setStatus(RequestStatus.CANCELLED);
        List<Quote> pendingQuotes = quoteRepository.findByRepairRequestIdAndStatus(requestId, QuoteStatus.PENDING);
        for (Quote quote : pendingQuotes) {
            quote.setStatus(QuoteStatus.REJECTED);
        }
        quoteRepository.saveAll(pendingQuotes);

        return toResponse(repairRequestRepository.save(request), true);
    }

    @Transactional
    public RepairRequestResponse uploadPhoto(Long requestId, MultipartFile file, Long customerId) {
        RepairRequest request = repairRequestRepository.findById(requestId)
                .orElseThrow(() -> new NotFoundException("Repair request not found: " + requestId));

        if (!request.getCustomer().getId().equals(customerId)) {
            throw new ForbiddenException("You can only upload photos to your own repair request");
        }
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Photo file must not be empty");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_IMAGE_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Only JPEG, PNG, WEBP, and GIF images are supported");
        }

        String extension = switch (contentType.toLowerCase()) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "image/gif" -> ".gif";
            default -> ".jpg";
        };

        try {
            Files.createDirectories(uploadDir);
            String filename = "request-" + requestId + "-" + UUID.randomUUID() + extension;
            Path target = uploadDir.resolve(filename).normalize();
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
            request.setPhotoUrl("/api/requests/" + requestId + "/photo/" + filename);
            return toResponse(repairRequestRepository.save(request), true);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store uploaded photo", ex);
        }
    }

    public Resource loadPhoto(String filename) {
        try {
            Path filePath = uploadDir.resolve(filename).normalize();
            if (!filePath.startsWith(uploadDir)) {
                throw new BadRequestException("Invalid photo path");
            }
            Resource resource = new UrlResource(filePath.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                throw new NotFoundException("Photo not found: " + filename);
            }
            return resource;
        } catch (IOException ex) {
            throw new NotFoundException("Photo not found: " + filename);
        }
    }

    private boolean canViewExactAddress(RepairRequest request, Long currentUserId) {
        if (request.getCustomer().getId().equals(currentUserId)) {
            return true;
        }
        return bookingRepository.findByRepairRequestId(request.getId())
                .map(Booking::getProvider)
                .map(provider -> provider.getId().equals(currentUserId))
                .orElse(false);
    }

    private String normalizeFilter(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private RepairRequestResponse toResponse(RepairRequest request, boolean includeExactAddress) {
        return new RepairRequestResponse(
                request.getId(),
                request.getCustomer().getId(),
                request.getCustomer().getName(),
                request.getTitle(),
                request.getDescription(),
                request.getCategory(),
                request.getArea(),
                includeExactAddress ? request.getExactAddress() : null,
                request.getPreferredDate(),
                request.getPhotoUrl(),
                request.getStatus(),
                request.getCreatedAt(),
                request.getUpdatedAt()
        );
    }
}
