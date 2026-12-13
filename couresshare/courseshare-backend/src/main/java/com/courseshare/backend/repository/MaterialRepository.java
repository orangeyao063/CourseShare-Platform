package com.courseshare.backend.repository;

import com.courseshare.backend.entity.Material;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MaterialRepository extends JpaRepository<Material, String> {

    long countByCourseIdAndStatus(String courseId, String status);

    List<Material> findByCourseIdAndStatus(String courseId, String status);

    java.util.Optional<Material> findByIdAndStatus(String id, String status);

    boolean existsByFileUrlIn(java.util.Collection<String> fileUrls);

    boolean existsByFileUrlInAndStatus(java.util.Collection<String> fileUrls, String status);

    @Query("select m.id from Material m where m.courseId = :courseId")
    List<String> findIdsByCourseId(@Param("courseId") String courseId);

    boolean existsByCourseId(String courseId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("update Material m set m.downloads = coalesce(m.downloads, 0) + 1 where m.id = :id and m.status = 'active'")
    int incrementDownloads(@Param("id") String id);

    @Query("select coalesce(m.downloads, 0) from Material m where m.id = :id")
    int downloadCount(@Param("id") String id);

    @Query("select m.courseId from Material m where m.id = :id")
    java.util.Optional<String> findCourseIdByMaterialId(@Param("id") String id);

    List<Material> findByUploaderOpenidOrderByCreatedAtDesc(String uploaderOpenid);

    @Query("select m.id from Material m where m.agentDocId is not null and m.status = 'active' "
            + "and m.indexStatus in ('PENDING', 'INDEXING') order by m.updatedAt, m.id")
    List<String> findPendingIndexIds(org.springframework.data.domain.Pageable page);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Material m where m.id = :id")
    java.util.Optional<Material> findForIndexUpdate(@Param("id") String id);
}
