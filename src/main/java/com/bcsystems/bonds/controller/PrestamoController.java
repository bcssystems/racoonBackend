package com.bcsystems.bonds.controller;
import com.bcsystems.bonds.domain.en.EstadoPrestamo;
import com.bcsystems.bonds.dto.*;
import com.bcsystems.bonds.service.NominaService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/prestamos")
public class PrestamoController {
    private final NominaService service;

    public PrestamoController(NominaService service) { this.service = service; }

    @GetMapping
    @PreAuthorize("hasAuthority('PRESTAMOS_VER')")
    public Page<PrestamoResponse> listar(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) EstadoPrestamo estado) {
        return service.listarPrestamosPagina(page, size, search, estado);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PRESTAMOS_CREAR')")
    public PrestamoResponse crear(@RequestBody PrestamoRequest request) {
        return service.crearPrestamoResponse(request);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PRESTAMOS_VER')")
    public PrestamoResponse detalle(@PathVariable Long id) { return service.detallePrestamo(id); }

    @GetMapping("/{id}/parcialidades")
    @PreAuthorize("hasAuthority('PRESTAMOS_VER')")
    public java.util.List<PrestamoParcialidadResponse> parcialidades(@PathVariable Long id) {
        return service.detallePrestamo(id).parcialidades();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PRESTAMOS_CREAR')")
    public PrestamoResponse actualizar(@PathVariable Long id, @RequestBody PrestamoUpdateRequest request) {
        return service.actualizarPrestamo(id, request);
    }

    @PostMapping("/{id}/cancelar")
    @PreAuthorize("hasAuthority('PRESTAMOS_CREAR')")
    public PrestamoResponse cancelar(@PathVariable Long id) { return service.cancelarPrestamo(id); }
}

