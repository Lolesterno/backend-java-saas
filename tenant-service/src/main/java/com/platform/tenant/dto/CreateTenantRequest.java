package com.platform.tenant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(
        @NotBlank String name,
        @NotBlank @Size(min = 3, max = 50)
        @Pattern(regexp = "^[a-z0-9-]+$", message = "slug solo puede contener letras minusculas, numeros y guiones")
        String slug,
        @NotBlank String ownerId
) {
}
