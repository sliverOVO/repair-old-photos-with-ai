package com.graduation.photoai.repository;

import com.graduation.photoai.entity.PhotoRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PhotoRecordRepository extends JpaRepository<PhotoRecord, Long> {
    List<PhotoRecord> findByUserIdOrderByCreatedAtDesc(Long userId);
}
