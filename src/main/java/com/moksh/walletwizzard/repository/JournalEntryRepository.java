package com.moksh.walletwizzard.repository;

import com.moksh.walletwizzard.entity.JournalEntry;
import com.moksh.walletwizzard.enums.EntryType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JournalEntryRepository extends JpaRepository<JournalEntry, UUID> {

    /**
     * Fetches entries with their lines in a single query (JOIN FETCH avoids N+1).
     * RLS scopes results to the current user automatically.
     */
    @Query("""
            SELECT DISTINCT je FROM JournalEntry je
            LEFT JOIN FETCH je.lines l
            LEFT JOIN FETCH l.account
            WHERE je.date BETWEEN :from AND :to
            ORDER BY je.date DESC, je.createdAt DESC
            """)
    List<JournalEntry> findByFiltersWithLines(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable
    );

    // Separate overload for when entryType is provided — JPQL cannot handle a null enum
    // bind parameter in a conditional expression (Hibernate type inference fails at runtime).
    @Query("""
            SELECT DISTINCT je FROM JournalEntry je
            LEFT JOIN FETCH je.lines l
            LEFT JOIN FETCH l.account
            WHERE je.date BETWEEN :from AND :to
              AND je.entryType = :entryType
            ORDER BY je.date DESC, je.createdAt DESC
            """)
    List<JournalEntry> findByFiltersAndTypeWithLines(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("entryType") EntryType entryType,
            Pageable pageable
    );

    /**
     * Entries that touch a specific account, with lines pre-fetched.
     */
    @Query("""
            SELECT DISTINCT je FROM JournalEntry je
            JOIN je.lines l
            LEFT JOIN FETCH je.lines fl
            LEFT JOIN FETCH fl.account
            WHERE l.account.id = :accountId
              AND je.date BETWEEN :from AND :to
            ORDER BY je.date DESC, je.createdAt DESC
            """)
    List<JournalEntry> findByAccountWithLines(
            @Param("accountId") UUID accountId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable
    );

    /** These entries with their lines (no paging here: the page of ids is chosen in SQL first). */
    @Query("""
            SELECT DISTINCT je FROM JournalEntry je
            LEFT JOIN FETCH je.lines l
            LEFT JOIN FETCH l.account
            WHERE je.id IN :ids
            """)
    List<JournalEntry> findAllWithLinesByIdIn(@Param("ids") java.util.Collection<UUID> ids);

    /** Single entry with its lines — used for detail view. */
    @Query("""
            SELECT je FROM JournalEntry je
            LEFT JOIN FETCH je.lines l
            LEFT JOIN FETCH l.account
            WHERE je.id = :id
            """)
    Optional<JournalEntry> findByIdWithLines(@Param("id") UUID id);

    /** All entries referencing a domain object (e.g. all payments for loan #X). */
    @Query("""
            SELECT je FROM JournalEntry je
            LEFT JOIN FETCH je.lines l
            LEFT JOIN FETCH l.account
            WHERE je.referenceId = :referenceId
            ORDER BY je.date DESC
            """)
    List<JournalEntry> findByReferenceIdWithLines(@Param("referenceId") UUID referenceId);

    /** Like existsByReferenceIdAndEntryType, but a voided entry doesn't count (it can be recorded again after an undo). */
    @Query("""
            SELECT count(je) > 0 FROM JournalEntry je
            WHERE je.referenceId = :referenceId AND je.entryType = :entryType
              AND NOT EXISTS (SELECT 1 FROM JournalEntry v WHERE v.referenceId = je.id
                              AND v.entryType = com.moksh.walletwizzard.enums.EntryType.ADJUSTMENT AND v.description LIKE 'VOID — %')
            """)
    boolean existsLiveByReferenceIdAndEntryType(@Param("referenceId") UUID referenceId,
                                                @Param("entryType") com.moksh.walletwizzard.enums.EntryType entryType);

    boolean existsByReferenceIdAndEntryType(@Param("referenceId") UUID referenceId,
                                            @Param("entryType") com.moksh.walletwizzard.enums.EntryType entryType);
}
