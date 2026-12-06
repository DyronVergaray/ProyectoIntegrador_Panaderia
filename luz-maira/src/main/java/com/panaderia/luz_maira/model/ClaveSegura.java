package com.panaderia.luz_maira.model;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Anotación de validación: la contraseña debe ser segura (ver ClaveSeguraValidator).
 * Se pone sobre el campo password de los formularios que crean o cambian contraseñas.
 */
@Documented
@Constraint(validatedBy = ClaveSeguraValidator.class)
@Target({ ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface ClaveSegura {

    String message() default "La contraseña no es segura";

    Class<?>[] groups() default { };

    Class<? extends Payload>[] payload() default { };
}
