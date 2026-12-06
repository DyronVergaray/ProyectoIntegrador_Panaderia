/* =====================================================================
   Panadería Luz Mayra - Descripción del producto: de TEXT a VARCHAR(1000)
   Ejecutar DESPUÉS de 14. Se puede ejecutar varias veces.
   Motivo (prueba de seguridad 11): el tipo TEXT acepta hasta 2 GB, así que un texto enorme
   podía llegar a la base de datos. Con VARCHAR(1000) la propia BD pone el límite
   (la aplicación ya rechaza más de 1000 caracteres en ProductoForm).
   ===================================================================== */
USE PanaderiaLuzMayra;
GO

-- 1) Si alguna descripción pasara de 1000 caracteres, se recorta (si no, el ALTER fallaría)
UPDATE Producto
SET descripcion = LEFT(CAST(descripcion AS VARCHAR(MAX)), 1000)
WHERE DATALENGTH(descripcion) > 1000;
GO

-- 2) Cambio de tipo (solo si todavía es TEXT)
IF EXISTS (SELECT 1 FROM sys.columns
           WHERE object_id = OBJECT_ID('Producto') AND name = 'descripcion'
             AND TYPE_NAME(system_type_id) = 'text')
    ALTER TABLE Producto ALTER COLUMN descripcion VARCHAR(1000) NULL;
GO

-- 3) Comprobación: debe mostrar varchar y 1000
SELECT TYPE_NAME(system_type_id) AS tipo, max_length AS largo
FROM sys.columns
WHERE object_id = OBJECT_ID('Producto') AND name = 'descripcion';
GO
