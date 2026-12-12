package com.moksh.walletwizzard.dto;

import com.moksh.walletwizzard.entity.Person;

import java.time.Instant;
import java.util.UUID;

/** API view of a {@link Person}; same JSON shape as the entity. */
public record PersonDto(
        UUID id,
        String name,
        String phone,
        String email,
        String notes,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public static PersonDto from(Person p) {
        return new PersonDto(p.getId(), p.getName(), p.getPhone(), p.getEmail(), p.getNotes(), p.getVersion(),
                p.getCreatedAt(), p.getUpdatedAt());
    }
}
