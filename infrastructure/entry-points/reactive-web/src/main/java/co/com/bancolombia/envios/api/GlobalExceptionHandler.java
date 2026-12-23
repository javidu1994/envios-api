package co.com.bancolombia.envios.api;

import co.com.bancolombia.envios.api.dto.ErrorResponse;
import co.com.bancolombia.envios.model.exception.DomainException;
import lombok.extern.java.Log;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ServerWebInputException;

import java.util.logging.Level;

/** Traduce los errores a respuestas HTTP consistentes. No expone detalles internos en los errores 500. */
@Log
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> dominio(DomainException e) {
        return ResponseEntity.status(estadoHttp(e.codigo())).body(ErrorResponse.de(e.codigo(), e.getMessage()));
    }

    @ExceptionHandler(ServerWebInputException.class)
    public ResponseEntity<ErrorResponse> entradaInvalida(ServerWebInputException e) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.de("SOLICITUD_INVALIDA", "La solicitud no se pudo interpretar: " + e.getReason()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> inesperado(Exception e) {
        log.log(Level.SEVERE, "Error inesperado", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.de("ERROR_INTERNO", "Ocurrio un error inesperado"));
    }

    static HttpStatus estadoHttp(String codigo) {
        return switch (codigo) {
            case "ENVIO_NO_ENCONTRADO" -> HttpStatus.NOT_FOUND;
            case "ESTADO_INVALIDO", "DATOS_INVALIDOS" -> HttpStatus.BAD_REQUEST;
            case "TRANSICION_INVALIDA" -> HttpStatus.UNPROCESSABLE_ENTITY;
            case "CAMBIO_DUPLICADO" -> HttpStatus.CONFLICT;
            case "CRM_NO_DISPONIBLE", "CUPO_DIARIO_AGOTADO" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
