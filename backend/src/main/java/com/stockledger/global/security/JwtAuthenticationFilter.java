package com.stockledger.global.security;

import com.stockledger.domain.member.Member;
import com.stockledger.domain.member.MemberRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Bearer 토큰이 유효하고 회원이 활성이면 LoginMember를 SecurityContext에 넣는다. 아니면 비워 둬서 401로 끝나게 한다.
 * 요청마다 회원을 PK로 한 번 읽는다(토큰 수명을 길게 둘 수 있는 이유).
 */
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String PREFIX = "Bearer ";

    private final MemberRepository memberRepository;
    private final JwtProvider jwtProvider;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(PREFIX)) {
            try {
                LoginMember claims = jwtProvider.parse(header.substring(PREFIX.length()));
                // 토큰의 역할이 아니라 지금 DB 상태를 쓴다: 비활성화·강등이 다음 요청부터 바로 적용된다
                Member current = memberRepository.findById(claims.memberId()).filter(Member::isActive).orElse(null);
                if (current == null) {
                    SecurityContextHolder.clearContext();
                    chain.doFilter(request, response);
                    return;
                }
                LoginMember member = new LoginMember(current.getId(), current.getStoreId(), current.getRole());
                var auth = new UsernamePasswordAuthenticationToken(member, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + member.role().name())));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
