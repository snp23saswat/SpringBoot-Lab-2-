package edu.sst.homerepairservicehub.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RepairRequestCreateRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title must be at most 150 characters")
        String title,

        @NotBlank(message = "Description is required")
        @Size(max = 2000, message = "Description must be at most 2000 characters")
        String description,

        @NotBlank(message = "Category is required")
        @Size(max = 80, message = "Category must be at most 80 characters")
        String category,

        @NotBlank(message = "Area is required")
        @Size(max = 100, message = "Area must be at most 100 characters")
        String area,

        @NotBlank(message = "Exact address is required")
        @Size(max = 300, message = "Exact address must be at most 300 characters")
        String exactAddress,

        @NotNull(message = "Preferred date is required")
        LocalDate preferredDate,

        @Size(max = 500, message = "Photo URL must be at most 500 characters")
        String photoUrl
) {
}
