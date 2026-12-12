package com.moksh.walletwizzard.repository;

import com.moksh.walletwizzard.entity.GroupMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface GroupMemberRepository extends JpaRepository<GroupMember, UUID> {

    @Query("SELECT gm FROM GroupMember gm JOIN FETCH gm.person WHERE gm.group.id = :groupId ORDER BY gm.createdAt")
    List<GroupMember> findByGroupIdWithPerson(UUID groupId);

    boolean existsByGroupIdAndPersonId(UUID groupId, UUID personId);

    int countByGroupId(UUID groupId);

    /** Returns [groupId, count] for all groups in one query. */
    @Query("SELECT gm.group.id, COUNT(gm) FROM GroupMember gm GROUP BY gm.group.id")
    List<Object[]> countPerGroup();

    void deleteByGroupId(UUID groupId);
}
