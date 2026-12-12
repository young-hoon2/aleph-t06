package com.aleph.pdsdiary;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.dao.DataAccessException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.Map;

@RestControllerAdvice(assignableTypes = DiaryController.class)
class ApiSafety {
    @ExceptionHandler(ResponseStatusException.class) ResponseEntity<?> known(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()==null?"요청을 처리할 수 없습니다.":e.getReason()));
    }
    @ExceptionHandler({MethodArgumentNotValidException.class,HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> invalid(Exception e) {return ResponseEntity.badRequest().body(Map.of("message","필수 입력, 날짜 형식, 글자 수, 시간 범위를 확인하세요."));}
    @ExceptionHandler(DataAccessException.class) ResponseEntity<?> db(DataAccessException e) {return ResponseEntity.status(503).body(Map.of("message","저장소 요청에 실패했습니다. 잠시 후 다시 조회해 확인하세요."));}
    @ExceptionHandler(Exception.class) ResponseEntity<?> other(Exception e) {return ResponseEntity.status(500).body(Map.of("message","요청 처리에 실패했습니다. 다시 조회해 주세요."));}
}
@Component
class SafetyHeaders implements Filter {
    public void doFilter(ServletRequest req,ServletResponse res,FilterChain chain)throws IOException,ServletException {
        var r=(HttpServletResponse)res;var h=(HttpServletRequest)req;
        r.setHeader("Content-Security-Policy","default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self' data:; object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
        r.setHeader("X-Content-Type-Options","nosniff");r.setHeader("Referrer-Policy","no-referrer");r.setHeader("X-Frame-Options","DENY");
        if(h.getRequestURI().startsWith("/api/"))r.setHeader("Cache-Control","no-store");
        // No cross-site browser writes. No login by T06 design; same-origin anonymous writes remain public.
        if(h.getRequestURI().startsWith("/api/") && !java.util.Set.of("GET","HEAD","OPTIONS").contains(h.getMethod()) && "cross-site".equals(h.getHeader("Sec-Fetch-Site"))) {r.sendError(403);return;}
        chain.doFilter(req,res);
    }
}
