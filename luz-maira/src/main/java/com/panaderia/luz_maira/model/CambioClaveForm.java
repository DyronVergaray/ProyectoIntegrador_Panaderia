package com.panaderia.luz_maira.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Datos para que un usuario cambie su propia contraseña.
 * La contraseña actual se pide siempre (así, quien deja la sesión abierta en un equipo ajeno no puede cambiarla);
 * la nueva debe cumplir las mismas reglas de seguridad que al registrarse (@ClaveSegura).
 */
public record CambioClaveForm(
        @NotBlank(message = "Ingresa tu contraseña actual")
        @Size(max = 50, message = "La contraseña admite máximo 50 caracteres") String actual,
        @NotBlank(message = "Ingresa la contraseña nueva")
        @Size(max = 50, message = "La contraseña admite máximo 50 caracteres")
        @ClaveSegura String nueva) { }
