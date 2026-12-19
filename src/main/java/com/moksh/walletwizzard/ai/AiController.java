package com.moksh.walletwizzard.ai;

import java.time.LocalDate;

import com.moksh.walletwizzard.ai.AiDtos.AiStatus;
import com.moksh.walletwizzard.ai.AiDtos.CategorizeRequest;
import com.moksh.walletwizzard.ai.AiDtos.CategoryGuess;
import com.moksh.walletwizzard.ai.AiDtos.Profile;
import com.moksh.walletwizzard.ai.AiDtos.ChatReply;
import com.moksh.walletwizzard.ai.AiDtos.ChatRequest;
import com.moksh.walletwizzard.ai.AiDtos.Insights;
import com.moksh.walletwizzard.ai.AiDtos.ParseRequest;
import com.moksh.walletwizzard.ai.AiDtos.TransactionDraft;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.util.List;

/** The in-app AI assistant. Every endpoint answers 503 while the server has no AI model configured. */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiController {

    private final AiService ai;

    /** Whether the app should show its AI features at all. */
    @GetMapping("/status")
    public AiStatus status() {
        return new AiStatus(ai.enabled(), ai.model());
    }

    @GetMapping("/recap")
    public Insights recap(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week) {
        return ai.recap(week);
    }

    @PostMapping("/nudge")
    public AiDtos.Nudge nudge(@Valid @RequestBody AiDtos.NudgeRequest request) {
        return ai.nudge(request);
    }

    /** Turns a note typed on a bank-SMS notification into the entry to record (the app records it). */
    @PostMapping("/resolve")
    public AiDtos.Resolution resolve(@Valid @RequestBody AiDtos.ResolveRequest request) {
        return ai.resolve(request);
    }

    @GetMapping("/profile")
    public Profile profile() {
        return ai.profile();
    }

    @PutMapping("/profile")
    public Profile saveProfile(@Valid @RequestBody Profile profile) {
        return ai.saveProfile(profile.about());
    }

    @PostMapping("/chat")
    public ChatReply chat(@Valid @RequestBody ChatRequest request) {
        return ai.chat(request.summary(), request.messages());
    }

    @PostMapping("/parse")
    public TransactionDraft parse(@Valid @RequestBody ParseRequest request) {
        return ai.parse(request.text());
    }

    @PostMapping("/categorize")
    public List<CategoryGuess> categorize(@Valid @RequestBody CategorizeRequest request) {
        return ai.categorize(request.payees());
    }

    @GetMapping("/insights")
    public Insights insights(@RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ai.insights(month);
    }
}
