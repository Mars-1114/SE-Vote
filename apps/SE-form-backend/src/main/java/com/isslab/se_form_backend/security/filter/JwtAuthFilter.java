package com.isslab.se_form_backend.security.filter;
import com.isslab.se_form_backend.security.JwtUtil;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;
public class JwtAuthFilter extends OncePerRequestFilter {
 private final JwtUtil jwtUtil;
 public JwtAuthFilter(JwtUtil jwtUtil) { this.jwtUtil=jwtUtil; }
 @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
  String header=request.getHeader("Authorization");
  if(header!=null && header.startsWith("Bearer ")) {
   try {
    var claims=jwtUtil.extractAllClaims(header.substring(7));
    String username=claims.getSubject(); Object value=claims.get("roles");
    if(username!=null && !username.isBlank() && value instanceof List<?> roles && !roles.isEmpty()
      && roles.stream().allMatch(role->role instanceof String text && !text.isBlank())) {
     var authorities=roles.stream().map(role->new SimpleGrantedAuthority((String)role)).toList();
     SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(username,null,authorities));
    }
   } catch(JwtException | IllegalArgumentException ex) { SecurityContextHolder.clearContext(); }
  }
  chain.doFilter(request,response);
 }
}
