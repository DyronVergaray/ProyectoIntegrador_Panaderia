/* =====================================================================
   Panadería Luz Mayra - Ingreso directo de productos de proveedores (ej. Inca Kola, bebidas)
   Ejecutar DESPUÉS de 13. Se puede ejecutar varias veces.
   Estos productos llegan ya terminados: al registrar el ingreso, el stock del producto del
   catálogo sube de inmediato (no pasa por "En camino" como los productos base).
   Esta tabla guarda el historial de cada ingreso.
   ===================================================================== */
USE PanaderiaLuzMayra;
GO

IF OBJECT_ID('Ingreso_Producto') IS NULL
CREATE TABLE Ingreso_Producto (
    id_ingreso   INT IDENTITY(1,1) NOT NULL,
    id_producto  INT NOT NULL,
    id_proveedor INT NOT NULL,
    cantidad     INT NOT NULL,
    costo_total  DECIMAL(10,2) NULL,                         -- lo que se pagó al proveedor (opcional)
    fecha        DATETIME2 NOT NULL DEFAULT SYSDATETIME(),
    CONSTRAINT PK_Ingreso_Producto  PRIMARY KEY (id_ingreso),
    CONSTRAINT FK_Ingreso_Producto  FOREIGN KEY (id_producto)  REFERENCES Producto(id_producto),
    CONSTRAINT FK_Ingreso_Proveedor FOREIGN KEY (id_proveedor) REFERENCES Proveedor_identidad(id_proveedor),
    CONSTRAINT CK_Ingreso_Cantidad  CHECK (cantidad > 0)
);
GO
