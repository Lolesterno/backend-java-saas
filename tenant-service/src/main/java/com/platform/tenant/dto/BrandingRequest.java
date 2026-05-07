package com.platform.tenant.dto;

public record BrandingRequest(
        String displayName,
        String logoUrl,
        String primaryColor,
        String secondaryColor,
        String faviconUrl,
        String customDomain
) {
}
