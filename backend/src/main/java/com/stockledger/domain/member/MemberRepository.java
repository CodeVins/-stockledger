package com.stockledger.domain.member;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<Member> findByIdAndStoreId(Long id, Long storeId);

    List<Member> findAllByStoreIdOrderByIdAsc(Long storeId);
}
