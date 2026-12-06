package com.panaderia.luz_maira.model;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Ingreso directo de un producto terminado que trae un proveedor (ej. gaseosas). El costo es opcional. */
public record IngresoProductoForm(
        @NotNull(message = "Elige el proveedor") Integer idProveedor,
        @NotNull(message = "Elige el producto") Integer idProducto,
        @NotNull(message = "Ingresa la cantidad")
        @Min(value = 1, message = "La cantidad debe ser desde 1")
        @Max(value = 100000, message = "La cantidad es demasiado grande") Integer cantidad,
        @DecimalMin(value = "0", message = "El costo no puede ser negativo")
        @Digits(integer = 8, fraction = 2, message = "El costo admite máximo 2 decimales") BigDecimal costoTotal) { }
