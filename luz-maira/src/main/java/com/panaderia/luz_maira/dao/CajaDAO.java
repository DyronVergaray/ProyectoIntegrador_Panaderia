package com.panaderia.luz_maira.dao;

import java.sql.Timestamp;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.panaderia.luz_maira.model.Caja;

/**
 * Consultas de la caja (solo ventas "Presencial"). Tablas: Pedido_Gestion, Carrito, Carrito_Objetos, Producto, Usuario.
 * Las ventas canceladas no cuentan en el reporte. El carrito de una venta presencial pertenece a la cajera que la registró.
 */
@Repository
public class CajaDAO extends BaseDAO {

    // Momento exacto de la venta = fecha + hora (en una venta de caja la hora es la del registro)
    private static final String MOMENTO =
            "DATEADD(SECOND, DATEDIFF(SECOND, '00:00:00', pg.hora_asignada), CAST(pg.pedido_fecha AS DATETIME2))";

    private static final String DESDE_VENTAS =
            " FROM Pedido_Gestion pg JOIN Carrito c ON c.id_carrito = pg.id_carrito"
            + " JOIN Tipo_Pedido tp ON tp.id_tipo = pg.id_tipo";

    public CajaDAO(JdbcTemplate jdbc) {
        super(jdbc);
    }

    /** Historial: todas las ventas presenciales del periodo (desde inclusive, hasta exclusivo; ambos opcionales). */
    public List<Caja.Venta> ventas(Timestamp desde, Timestamp hasta) {
        Clausula donde = filtro(desde, hasta, null, false);
        String sql = "SELECT TOP 500 pg.id_pedido, u.primer_nombre + ' ' + u.primer_apellido, "
                + "CONVERT(VARCHAR(10), pg.pedido_fecha, 23), CONVERT(VARCHAR(5), pg.hora_asignada, 108), "
                + "pg.estado_pedido, c.precio_total"
                + DESDE_VENTAS + " JOIN Usuario u ON u.id_usuario = c.id_usuario"
                + donde.sql() + " ORDER BY pg.pedido_fecha DESC, pg.hora_asignada DESC, pg.id_pedido DESC";
        return jdbc.query(sql, (rs, n) -> new Caja.Venta(rs.getInt(1), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getBigDecimal(6)), donde.args());
    }

    /** Productos vendidos en el periodo (sin canceladas); idCajera null = todas las cajeras. */
    public List<Caja.ProductoVendido> productosVendidos(Timestamp desde, Timestamp hasta, Integer idCajera) {
        Clausula donde = filtro(desde, hasta, idCajera, true);
        String sql = "SELECT p.nombre_producto, SUM(co.cantidad), SUM(co.cantidad * co.precio)"
                + DESDE_VENTAS + " JOIN Carrito_Objetos co ON co.id_carrito = c.id_carrito"
                + " JOIN Producto p ON p.id_producto = co.id_producto"
                + donde.sql() + " GROUP BY p.nombre_producto ORDER BY SUM(co.cantidad * co.precio) DESC, p.nombre_producto";
        return jdbc.query(sql, (rs, n) -> new Caja.ProductoVendido(rs.getString(1), rs.getInt(2), rs.getBigDecimal(3)),
                donde.args());
    }

    /** Número de ventas (sin canceladas) del periodo; idCajera null = todas las cajeras. */
    public int contarVentas(Timestamp desde, Timestamp hasta, Integer idCajera) {
        Clausula donde = filtro(desde, hasta, idCajera, true);
        Integer total = jdbc.queryForObject("SELECT COUNT(*)" + DESDE_VENTAS + donde.sql(), Integer.class, donde.args());
        return total == null ? 0 : total;
    }

    private Clausula filtro(Timestamp desde, Timestamp hasta, Integer idCajera, boolean sinCanceladas) {
        Clausula donde = new Clausula().y("tp.nombre_tipo = 'Presencial'");
        if (sinCanceladas) {
            donde.y("pg.estado_pedido <> 'Cancelado'");
        }
        if (desde != null) {
            donde.y(MOMENTO + " >= ?", desde);
        }
        if (hasta != null) {
            donde.y(MOMENTO + " < ?", hasta);
        }
        if (idCajera != null) {
            donde.y("c.id_usuario = ?", idCajera);
        }
        return donde;
    }
}
