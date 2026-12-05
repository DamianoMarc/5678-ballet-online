package it.ballet5678.booking.security;

import it.ballet5678.booking.model.Role;

public record AuthUser(Long id, String email, Role role) {}
