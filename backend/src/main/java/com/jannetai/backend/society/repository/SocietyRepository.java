package com.jannetai.backend.society.repository;

import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SocietyRepository extends JpaRepository<Society, Long> {

    Optional<Society> findByPublicId(String publicId);

    boolean existsBySlug(String slug);

    List<Society> findByStatusOrderByNameAsc(SocietyStatus status);

    List<Society> findAllByOrderByNameAsc();
}
