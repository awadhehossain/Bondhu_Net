package com.error404.bondhunet.repository;

import com.error404.bondhunet.entity.Peer;
import com.error404.bondhunet.entity.PeerStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PeerRepository extends JpaRepository<Peer, Long> {

    Optional<Peer> findByNodeId(String nodeId);

    List<Peer> findAllByOrderByStatusAscNodeNameAsc();

    long countByStatus(PeerStatus status);

    @Modifying
    @Query("update Peer p set p.status = :offline where p.status = :online and p.lastSeen < :cutoff")
    int markStalePeers(@Param("cutoff") LocalDateTime cutoff,
                       @Param("online") PeerStatus online,
                       @Param("offline") PeerStatus offline);
}
