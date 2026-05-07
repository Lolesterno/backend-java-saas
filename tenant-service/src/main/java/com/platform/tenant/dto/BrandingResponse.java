package com.platform.tenant.dto;

import java.util.UUID;

public record BrandingResponse(
        UUID tenantId,
        String displayName,
        String logoUrl,
        String primaryColor,
        String secondaryColor,
        String faviconUrl,
        String customDomain
) {
}
