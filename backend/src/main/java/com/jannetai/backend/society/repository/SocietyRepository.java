package com.jannetai.backend.society.repository;

import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SocietyRepository extends JpaRepository<Society, Long> {

    Optional<Society> findByPublicId(String publicId);

    boolean existsBySlug(String slug);

    List<Society> findByStatusOrderByNameAsc(SocietyStatus status);

    List<Society> findAllByOrderByNameAsc();

    /** Societies with the given status whose name or city contains the text, or whose PIN code matches. */
    @Query("select s from Society s where s.status = :status "
            + "and (lower(s.name) like :text or lower(s.city) like :text or s.pincode = :pincode) "
            + "order by s.name asc")
    List<Society> search(@Param("status") SocietyStatus status, @Param("text") String text,
                         @Param("pincode") String pincode, Pageable page);
}
