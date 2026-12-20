package com.moksh.walletwizzard.account;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** "Delete my account" must reach every table that holds user data. */
class AccountDataTest {

    private static final Set<String> NOT_PER_USER = Set.of("users", "journal_entry_tags");

    @Test
    void deleteCoversEveryTableCreatedByMigrations() throws Exception {
        Pattern create = Pattern.compile("CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?(\\w+)", Pattern.CASE_INSENSITIVE);
        Set<String> tables = new TreeSet<>();
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path f : files.toList()) create.matcher(Files.readString(f)).results().forEach(m -> tables.add(m.group(1).toLowerCase()));
        }
        tables.removeAll(NOT_PER_USER);
        assertThat(AccountData.TABLES).containsExactlyInAnyOrderElementsOf(tables);
    }
}
