package com.panaderia.luz_maira.model;

import java.text.Normalizer;
import java.util.Set;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Reglas de una contraseña segura (las mismas que muestra la barra del formulario, js/validaciones.js):
 *  - mínimo 8 caracteres
 *  - al menos una mayúscula, una minúscula, un número y un carácter especial
 *  - que no sea una contraseña muy común (aunque cumpla lo anterior, como "Password1!")
 */
public class ClaveSeguraValidator implements ConstraintValidator<ClaveSegura, String> {

    public static final int MINIMO = 8;

    /** Palabras demasiado comunes: se comparan solo las letras de la contraseña, en minúscula y sin tildes. */
    private static final Set<String> COMUNES = Set.of(
            "password", "contrasena", "qwerty", "admin", "administrador", "panaderia", "luzmayra",
            "abc", "abcd", "abcdef", "letmein", "welcome", "iloveyou", "cliente", "despachador",
            "entregador", "almacenero", "cajero", "usuario");

    @Override
    public boolean isValid(String clave, ConstraintValidatorContext contexto) {
        if (clave == null || clave.isEmpty()) {
            return true;                 // "obligatoria" ya lo controla @NotBlank
        }
        if (!cumpleRequisitos(clave)) {
            return mensaje(contexto, "La contraseña debe tener mínimo 8 caracteres, una mayúscula, una minúscula, un número y un carácter especial");
        }
        if (esComun(clave)) {
            return mensaje(contexto, "Esa contraseña es demasiado común. Elige otra más difícil de adivinar");
        }
        return true;
    }

    /** Usado también por las pruebas: ¿cumple los 5 requisitos? */
    public static boolean cumpleRequisitos(String clave) {
        boolean mayuscula = false;
        boolean minuscula = false;
        boolean numero = false;
        boolean especial = false;
        for (char c : clave.toCharArray()) {
            if (Character.isUpperCase(c)) {
                mayuscula = true;
            } else if (Character.isLowerCase(c)) {
                minuscula = true;
            } else if (Character.isDigit(c)) {
                numero = true;
            } else if (!Character.isWhitespace(c)) {
                especial = true;
            }
        }
        return clave.length() >= MINIMO && mayuscula && minuscula && numero && especial;
    }

    private static boolean esComun(String clave) {
        String sinTildes = Normalizer.normalize(clave, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String soloLetras = sinTildes.toLowerCase().replaceAll("[^a-z]", "");
        return COMUNES.contains(soloLetras);
    }

    /** Cambia el mensaje que verá el usuario según el motivo del rechazo. */
    private boolean mensaje(ConstraintValidatorContext contexto, String texto) {
        contexto.disableDefaultConstraintViolation();
        contexto.buildConstraintViolationWithTemplate(texto).addConstraintViolation();
        return false;
    }
}
