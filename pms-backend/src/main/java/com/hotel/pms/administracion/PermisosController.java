package com.hotel.pms.administracion;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.seguridad.Permisos;

/** Catálogo de permisos para poblar la administración de roles. */
@RestController
public class PermisosController {

    @GetMapping("/api/permisos")
    public List<String> listar() {
        return Permisos.VALIDOS;
    }
}
