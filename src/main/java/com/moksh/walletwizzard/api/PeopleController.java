package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.CreatePersonRequest;
import com.moksh.walletwizzard.dto.PersonBalanceDto;
import com.moksh.walletwizzard.dto.PersonDto;
import com.moksh.walletwizzard.entity.Person;
import com.moksh.walletwizzard.service.LoanScheduleService;
import com.moksh.walletwizzard.service.PersonService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/people")
@RequiredArgsConstructor
public class PeopleController {

    private final PersonService personService;
    private final LoanScheduleService loanScheduleService;

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<PersonDto> create(@Valid @RequestBody CreatePersonRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(PersonDto.from(personService.createPerson(request)));
    }

    @GetMapping
    public List<Person> list() {
        return personService.listPeople();
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PutMapping("/{id}")
    public PersonDto update(@PathVariable UUID id, @Valid @RequestBody CreatePersonRequest request) {
        return PersonDto.from(personService.update(id, request));
    }

    @GetMapping("/{id}/balance")
    public PersonBalanceDto balance(@PathVariable UUID id) {
        return loanScheduleService.getPersonBalance(id);
    }
}
