package com.panaderia.luz_maira.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.dao.DashboardDAO;
import com.panaderia.luz_maira.dao.DashboardDAO.MateriaBruta;
import com.panaderia.luz_maira.model.Dashboard;
import com.panaderia.luz_maira.model.FiltroDashboard;

/** Junta las consultas del dashboard y calcula variaciones, porcentajes y alertas. */
@Service
public class DashboardService {

    private static final int PRODUCTOS_VISIBLES = 5;
    private static final double DIAS_MINIMOS_STOCK = 3;
    private static final int MAX_DIAS_PERSONALIZADO = 366;      // un intervalo manual no puede pasar de un año

    private final DashboardDAO dao;

    public DashboardService(DashboardDAO dao) {
        this.dao = dao;
    }

    public Dashboard obtener(String rango, String desde, String hasta, List<String> dias, List<Integer> productos, List<String> estados) {
        return obtener(rango, desde, hasta, dias, productos, estados, false);
    }

    /**
     * rango: "7", "30", "mes" o "personalizado" (en ese caso se usan las fechas manuales desde/hasta, formato AAAA-MM-DD).
     * completo = true entrega todos los productos y materias (para el reporte de Excel).
     */
    public Dashboard obtener(String rango, String textoDesde, String textoHasta, List<String> dias, List<Integer> productos,
                             List<String> estados, boolean completo) {
        LocalDate[] periodo = periodo(rango, textoDesde, textoHasta);
        LocalDate desde = periodo[0];
        LocalDate hasta = periodo[1];
        final LocalDate fin = hasta;                 // copia fija: las lambdas de abajo no pueden usar una variable que cambia
        final LocalDate inicio = desde;
        int totalDias = (int) ChronoUnit.DAYS.between(desde, hasta) + 1;

        // Solo se aceptan días marcados que estén dentro del periodo
        List<LocalDate> diasMarcados = (dias == null ? List.<String>of() : dias).stream()
                .map(LocalDate::parse).filter(d -> !d.isBefore(inicio) && !d.isAfter(fin)).toList();
        FiltroDashboard filtro = new FiltroDashboard(desde, hasta, diasMarcados,
                productos == null ? List.of() : productos, estados == null ? List.of() : estados);

        // Periodo anterior de igual duración (solo se compara si no hay días marcados)
        boolean comparar = diasMarcados.isEmpty();
        FiltroDashboard anterior = filtro.conPeriodo(desde.minusDays(totalDias), desde.minusDays(1));

        return new Dashboard(
                new Dashboard.Rango(desde.toString(), hasta.toString(), totalDias),
                indicadores(filtro, anterior, comparar),
                ventasPorDia(filtro),
                productos(filtro, anterior, comparar, completo),
                dao.estados(filtro),
                materias(filtro, completo),
                alerta(filtro, diasMarcados.isEmpty() ? totalDias : diasMarcados.size()));
    }

    /**
     * Convierte el rango elegido ("7", "30", "mes" o "personalizado") en las fechas [desde, hasta].
     * Lo usan este servicio y el reporte de análisis, para que ambos miren exactamente el mismo periodo.
     */
    public LocalDate[] periodo(String rango, String textoDesde, String textoHasta) {
        LocalDate hoy = LocalDate.now();
        LocalDate desde;
        LocalDate hasta = hoy;
        if (rango.equals("personalizado")) {
            desde = fecha(textoDesde, "inicial");
            hasta = fecha(textoHasta, "final");
            if (hasta.isAfter(hoy)) {
                hasta = hoy;                       // no hay ventas en el futuro
            }
            if (desde.isAfter(hasta)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha inicial no puede ser posterior a la final");
            }
            if (ChronoUnit.DAYS.between(desde, hasta) >= MAX_DIAS_PERSONALIZADO) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El intervalo máximo es de " + MAX_DIAS_PERSONALIZADO + " días");
            }
        } else {
            desde = switch (rango) {
                case "7" -> hoy.minusDays(6);
                case "mes" -> hoy.withDayOfMonth(1);
                default -> hoy.minusDays(29);
            };
        }
        return new LocalDate[]{desde, hasta};
    }

    /** Lee una fecha manual; avisa con un 400 si falta o no es válida. */
    private LocalDate fecha(String texto, String cual) {
        try {
            return LocalDate.parse(texto);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha " + cual + " no es válida");
        }
    }

    // ---------- Indicadores ----------
    private Dashboard.Kpis indicadores(FiltroDashboard f, FiltroDashboard anterior, boolean comparar) {
        Object[] actual = dao.indicadores(f);
        BigDecimal ventas = (BigDecimal) actual[0];
        Double variacion = null;
        if (comparar) {
            variacion = variacion(ventas, (BigDecimal) dao.indicadores(anterior)[0]);
        }
        return new Dashboard.Kpis(ventas, variacion, (int) actual[1], (int) actual[2], (int) actual[3]);
    }

    // ---------- Ventas por día (rellena con 0 los días sin ventas) ----------
    private List<Dashboard.PuntoVenta> ventasPorDia(FiltroDashboard f) {
        Map<LocalDate, BigDecimal> reales = dao.ventasPorDia(f);
        List<Dashboard.PuntoVenta> puntos = new ArrayList<>();
        for (LocalDate d = f.desde(); !d.isAfter(f.hasta()); d = d.plusDays(1)) {
            puntos.add(new Dashboard.PuntoVenta(d.toString(), reales.getOrDefault(d, BigDecimal.ZERO)));
        }
        return puntos;
    }

    // ---------- Productos: los más vendidos + los seleccionados, con su variación ----------
    private List<Dashboard.ProductoVenta> productos(FiltroDashboard f, FiltroDashboard anterior, boolean comparar, boolean completo) {
        List<Dashboard.ProductoVenta> todos = dao.productos(f);
        Map<Integer, BigDecimal> ventasAnteriores = new HashMap<>();
        if (comparar) {
            dao.productos(anterior).forEach(p -> ventasAnteriores.put(p.id(), p.ventas()));
        }
        List<Dashboard.ProductoVenta> resultado = new ArrayList<>();
        for (int i = 0; i < todos.size(); i++) {
            Dashboard.ProductoVenta p = todos.get(i);
            if (completo || i < PRODUCTOS_VISIBLES || f.productos().contains(p.id())) {
                Double var = comparar ? variacion(p.ventas(), ventasAnteriores.get(p.id())) : null;
                resultado.add(new Dashboard.ProductoVenta(p.id(), p.nombre(), p.unidades(), p.ventas(), p.ingresoProm(), var));
            }
        }
        return resultado;
    }

    // ---------- Materias primas ----------
    private List<Dashboard.Materia> materias(FiltroDashboard f, boolean completo) {
        return dao.materias(f).stream()
                .map(m -> new Dashboard.Materia(m.nombre(), m.unidad(), m.consumo(), porcentajeConsumido(m)))
                .sorted(Comparator.comparingDouble(Dashboard.Materia::porcentaje).reversed())
                .limit(completo ? Long.MAX_VALUE : 3).toList();
    }

    /** Consumo del periodo frente al inventario (consumo + stock actual). */
    private double porcentajeConsumido(MateriaBruta m) {
        if (m.stock() == null) {
            return 0;
        }
        BigDecimal total = m.consumo().add(m.stock());
        return total.signum() == 0 ? 0 : redondear(m.consumo().doubleValue() / total.doubleValue() * 100);
    }

    /**
     * Avisa de la materia prima en riesgo: primero las que llegaron a su stock mínimo y,
     * si no hay, la que se acabaría antes (menos de 3 días de stock).
     */
    private Dashboard.Alerta alerta(FiltroDashboard f, int dias) {
        Dashboard.Alerta peor = null;
        for (MateriaBruta m : dao.materias(f)) {
            if (m.stock() == null) {
                continue;
            }
            boolean bajoMinimo = m.stockMinimo() != null && m.stock().compareTo(m.stockMinimo()) <= 0;
            double promedioDiario = m.consumo().doubleValue() / Math.max(dias, 1);
            double diasDeStock = promedioDiario <= 0 ? 999 : redondear(m.stock().doubleValue() / promedioDiario);
            if (!bajoMinimo && diasDeStock >= DIAS_MINIMOS_STOCK) {
                continue;
            }
            boolean mejor = peor == null || (bajoMinimo && !peor.bajoMinimo())
                    || (bajoMinimo == peor.bajoMinimo() && diasDeStock < peor.diasDeStock());
            if (mejor) {
                peor = new Dashboard.Alerta(m.nombre(), diasDeStock, bajoMinimo);
            }
        }
        return peor;
    }

    // ---------- Utilidades ----------
    private Double variacion(BigDecimal actual, BigDecimal anterior) {
        if (anterior == null || anterior.signum() == 0) {
            return null;
        }
        return redondear(actual.subtract(anterior).doubleValue() / anterior.doubleValue() * 100);
    }

    private double redondear(double valor) {
        return BigDecimal.valueOf(valor).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
