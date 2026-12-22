package edu.sst.homerepairservicehub.dto;

import edu.sst.homerepairservicehub.entity.Role;

public record AuthResponse(
        String token,
        Long userId,
        String name,
        String email,
        Role role
) {
}
