package com.panaderia.luz_maira.model;


import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Datos que se envían al crear un usuario (registro de cliente o alta hecha por el administrador).
 * Los nombres solo admiten letras (con tildes, ñ o ü) y la contraseña debe ser segura (@ClaveSegura).
 */
public record UsuarioForm(
        @NotBlank(message = "El primer nombre es obligatorio")
        @Size(max = 20, message = "El primer nombre admite máximo 20 caracteres")
        @Pattern(regexp = Reglas.NOMBRE, message = "Primer nombre: " + Reglas.MENSAJE_NOMBRE) String primerNombre,
        @NotBlank(message = "El primer apellido es obligatorio")
        @Size(max = 20, message = "El primer apellido admite máximo 20 caracteres")
        @Pattern(regexp = Reglas.NOMBRE, message = "Primer apellido: " + Reglas.MENSAJE_NOMBRE) String primerApellido,
        @Size(max = 20, message = "El segundo apellido admite máximo 20 caracteres")
        @Pattern(regexp = Reglas.NOMBRE, message = "Segundo apellido: " + Reglas.MENSAJE_NOMBRE) String segundoApellido,
        @Pattern(regexp = "\\d{9}", message = "El teléfono debe tener exactamente 9 dígitos") String telefono,
        @NotBlank(message = "El correo es obligatorio")
        @Email(message = "Ingresa un correo válido")
        @Size(max = 100, message = "El correo admite máximo 100 caracteres") String email,
        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 50, message = "La contraseña admite máximo 50 caracteres")
        @ClaveSegura String password,
        Integer idRol) { }
