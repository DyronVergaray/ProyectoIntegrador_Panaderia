package com.panaderia.luz_maira.model;

/**
 * Reglas de texto compartidas por los formularios (un solo lugar para no repetirlas).
 * Patrón: constantes que se usan en las anotaciones de validación (@Pattern) de los records.
 */
public final class Reglas {

    private Reglas() { }

    /** Letras permitidas en nombres: A-Z, a-z, tildes, ñ y ü. */
    private static final String LETRAS = "A-Za-zÁÉÍÓÚÜÑáéíóúüñ";

    /**
     * Nombre o apellido: solo letras, con espacios simples entre palabras ("De la Cruz").
     * Rechaza números, emojis y símbolos. El texto vacío pasa (el segundo apellido es opcional;
     * los campos obligatorios ya llevan @NotBlank).
     */
    public static final String NOMBRE = "^$|^[" + LETRAS + "]+( [" + LETRAS + "]+)*$";

    public static final String MENSAJE_NOMBRE = "Solo se permiten letras (con tildes, ñ o ü); sin números, emojis ni símbolos";
}
