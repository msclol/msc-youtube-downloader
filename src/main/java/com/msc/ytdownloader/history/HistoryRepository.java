package com.msc.ytdownloader.history;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HistoryRepository extends JpaRepository<HistoryEntry, Long> {

    Slice<HistoryEntry> findAllByOrderByFinishedAtDescIdDesc(Pageable pageable);

    @Query("""
            select h from HistoryEntry h
            where lower(h.title) like lower(concat('%', :query, '%'))
               or lower(h.url) like lower(concat('%', :query, '%'))
               or lower(h.folder) like lower(concat('%', :query, '%'))
            order by h.finishedAt desc, h.id desc
            """)
    Slice<HistoryEntry> search(@Param("query") String query, Pageable pageable);
}
