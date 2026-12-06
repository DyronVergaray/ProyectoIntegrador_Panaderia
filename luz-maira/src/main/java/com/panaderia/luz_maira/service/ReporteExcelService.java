package com.panaderia.luz_maira.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.panaderia.luz_maira.model.Analisis;
import com.panaderia.luz_maira.model.Dashboard;

/**
 * Convierte el dashboard (con los filtros que el administrador tenga marcados) en un archivo Excel (.xlsx)
 * usando Apache POI: una hoja de resumen y una hoja por cada gráfico/tabla del dashboard.
 * Incluye los datos de SQL Server (ventas, pedidos, inventario, clientes, entregas) y los de MongoDB
 * (calificaciones, comentarios y pedidos personalizados), para que el Excel traiga todo lo que muestra la pantalla.
 */
@Service
public class ReporteExcelService {

    private static final Logger log = LoggerFactory.getLogger(ReporteExcelService.class);
    private final DashboardService dashboard;
    private final AnalisisService analisis;

    public ReporteExcelService(DashboardService dashboard, AnalisisService analisis) {
        this.dashboard = dashboard;
        this.analisis = analisis;
    }

    public byte[] generar(String rango, String desde, String hasta, List<String> dias, List<Integer> productos, List<String> estados) {
        Dashboard datos = dashboard.obtener(rango, desde, hasta, dias, productos, estados, true);
        Analisis extra = analisis.obtener(rango, desde, hasta);          // reportes de análisis del mismo periodo
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Estilos e = new Estilos(libro);
            hojaResumen(libro, e, datos, extra, dias, productos, estados);
            hojaVentas(libro, e, datos);
            hojaProductos(libro, e, datos);
            hojaEstados(libro, e, datos);
            hojaMaterias(libro, e, datos);
            hojasAnalisis(libro, e, extra);
            libro.setForceFormulaRecalculation(true);      // Excel calcula los totales al abrir
            libro.write(salida);
            log.info("Reporte Excel generado: periodo {} a {}, {} bytes", datos.rango().desde(), datos.rango().hasta(), salida.size());
            return salida.toByteArray();
        } catch (IOException ex) {
            // Mensajes cortos para el log: la traza completa queda en errores.log
            if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("no space")) {
                log.error("Disco lleno: reporte no guardado", ex);
            }
            log.error("Falló la generación del reporte", ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo generar el reporte de Excel");
        }
    }

    // ---------- Hojas ----------
    private void hojaResumen(XSSFWorkbook libro, Estilos e, Dashboard d, Analisis a, List<String> dias, List<Integer> productos, List<String> estados) {
        Sheet hoja = libro.createSheet("Resumen");
        anchos(hoja, 34, 44);
        texto(hoja, 0, 0, "Reporte del negocio - Panadería Luz Mayra", e.titulo);
        texto(hoja, 1, 0, "Generado el " + LocalDate.now(), e.normal);

        // Filtros aplicados (lo que estaba marcado en el dashboard)
        Map<Integer, String> nombres = new HashMap<>();
        d.productos().forEach(p -> nombres.put(p.id(), p.nombre()));
        String productosMarcados = productos == null || productos.isEmpty() ? "Todos"
                : String.join(", ", productos.stream().map(id -> nombres.getOrDefault(id, "Producto " + id)).toList());
        cabecera(hoja, 3, e, "Filtro", "Valor");
        fila(hoja, 4, e, "Periodo", d.rango().desde() + " a " + d.rango().hasta() + " (" + d.rango().dias() + " días)");
        fila(hoja, 5, e, "Días marcados", dias == null || dias.isEmpty() ? "Todos" : String.join(", ", dias));
        fila(hoja, 6, e, "Productos marcados", productosMarcados);
        fila(hoja, 7, e, "Estados marcados", estados == null || estados.isEmpty() ? "Todos" : String.join(", ", estados));

        // Indicadores: las tarjetas del dashboard (ventas, pedidos, clientes, ticket, cancelaciones, calificación, gasto, atrasos)
        Dashboard.Kpis k = d.kpis();
        Analisis.Resumen r = a.resumen();
        cabecera(hoja, 9, e, "Indicador", "Valor");
        indicador(hoja, 10, e, "Ventas totales", k.ventas().doubleValue(), e.moneda, null);
        indicador(hoja, 11, e, "Variación vs. periodo anterior", k.variacionVentas(), e.porcentaje, "Sin comparación");
        indicador(hoja, 12, e, "Pedidos en la selección", (double) k.pedidos(), e.entero, null);
        indicador(hoja, 13, e, "Pedidos entregados", (double) k.entregados(), e.entero, null);
        indicador(hoja, 14, e, "Clientes atendidos", (double) k.clientes(), e.entero, null);
        indicador(hoja, 15, e, "Ticket promedio por pedido", r.ticketPromedio().doubleValue(), e.moneda, null);
        indicador(hoja, 16, e, "Pedidos cancelados", (double) r.cancelados(), e.entero, null);
        indicador(hoja, 17, e, "Tasa de cancelación", r.tasaCancelacion(), e.porcentaje, null);
        indicador(hoja, 18, e, "Calificación promedio (de 5)", r.calificacion(), e.decimal, "Sin calificaciones");
        indicador(hoja, 19, e, "Clientes que recomiendan", r.recomienda(), e.porcentaje, "Sin calificaciones");
        indicador(hoja, 20, e, "Gasto en proveedores", r.gastoProveedores().doubleValue(), e.moneda, null);
        indicador(hoja, 21, e, "Gasto sobre ventas", r.gastoSobreVentas(), e.porcentaje, "Sin ventas para comparar");
        indicador(hoja, 22, e, "Pedidos atrasados (fecha vencida)", (double) r.atrasados(), e.entero, null);
        if (d.alerta() != null) {
            texto(hoja, 24, 0, "ALERTA DE INVENTARIO", e.cabecera);
            texto(hoja, 24, 1, "Reponer " + d.alerta().materia() + (d.alerta().bajoMinimo()
                    ? " (por debajo del stock mínimo)" : " (stock para " + d.alerta().diasDeStock() + " días)"), e.normal);
        }
    }

    /** Fila "nombre | valor"; si el valor es null (aún no hay datos) escribe el texto vacio. */
    private void indicador(Sheet hoja, int fila, Estilos e, String nombre, Double valor, CellStyle estilo, String vacio) {
        texto(hoja, fila, 0, nombre, e.normal);
        if (valor == null) {
            texto(hoja, fila, 1, vacio, e.normal);
        } else {
            numero(hoja, fila, 1, valor, estilo);
        }
    }

    private void hojaVentas(XSSFWorkbook libro, Estilos e, Dashboard d) {
        Sheet hoja = libro.createSheet("Ventas por día");
        anchos(hoja, 16, 18);
        cabecera(hoja, 0, e, "Fecha", "Ventas (S/)");
        int fila = 1;
        for (Dashboard.PuntoVenta p : d.ventasPorDia()) {
            Row r = hoja.createRow(fila++);
            Cell fecha = r.createCell(0);
            fecha.setCellValue(LocalDate.parse(p.fecha()));
            fecha.setCellStyle(e.fecha);
            numero(hoja, fila - 1, 1, p.ventas().doubleValue(), e.moneda);
        }
        texto(hoja, fila, 0, "Total", e.cabecera);
        Cell total = hoja.getRow(fila).createCell(1);
        total.setCellFormula("SUM(B2:B" + fila + ")");
        total.setCellStyle(e.moneda);
        hoja.createFreezePane(0, 1);
    }

    private void hojaProductos(XSSFWorkbook libro, Estilos e, Dashboard d) {
        Sheet hoja = libro.createSheet("Productos");
        anchos(hoja, 34, 14, 16, 18, 14);
        cabecera(hoja, 0, e, "Producto", "Unidades", "Ventas (S/)", "Ingreso promedio (S/)", "Variación %");
        int fila = 1;
        for (Dashboard.ProductoVenta p : d.productos()) {
            Row r = hoja.createRow(fila++);
            r.createCell(0).setCellValue(p.nombre());
            numero(hoja, fila - 1, 1, p.unidades(), e.entero);
            numero(hoja, fila - 1, 2, p.ventas().doubleValue(), e.moneda);
            numero(hoja, fila - 1, 3, p.ingresoProm().doubleValue(), e.moneda);
            if (p.variacion() == null) {
                texto(hoja, fila - 1, 4, "—", e.normal);
            } else {
                numero(hoja, fila - 1, 4, p.variacion(), e.porcentaje);
            }
        }
        hoja.createFreezePane(0, 1);
    }

    private void hojaEstados(XSSFWorkbook libro, Estilos e, Dashboard d) {
        Sheet hoja = libro.createSheet("Estado de pedidos");
        anchos(hoja, 22, 14);
        cabecera(hoja, 0, e, "Estado", "Pedidos");
        int fila = 1;
        for (Dashboard.EstadoCantidad s : d.estados()) {
            Row r = hoja.createRow(fila++);
            r.createCell(0).setCellValue(s.estado());
            numero(hoja, fila - 1, 1, s.pedidos(), e.entero);
        }
    }

    private void hojaMaterias(XSSFWorkbook libro, Estilos e, Dashboard d) {
        Sheet hoja = libro.createSheet("Materias primas");
        anchos(hoja, 26, 16, 18, 22);
        cabecera(hoja, 0, e, "Materia prima", "Unidad", "Consumo", "% del inventario");
        int fila = 1;
        for (Dashboard.Materia m : d.materias()) {
            Row r = hoja.createRow(fila++);
            r.createCell(0).setCellValue(m.nombre());
            r.createCell(1).setCellValue(m.unidad());
            numero(hoja, fila - 1, 2, m.consumo().doubleValue(), e.entero);
            numero(hoja, fila - 1, 3, m.porcentaje(), e.porcentaje);
        }
    }


    // ---------- Hojas del reporte de análisis ----------
    // Formatos de columna: t = texto, e = entero, m = moneda (S/), p = porcentaje, d = decimal
    private void hojasAnalisis(XSSFWorkbook libro, Estilos e, Analisis a) {
        Analisis.Resumen r = a.resumen();
        tabla(libro, e, "Ventas por categoría", new String[]{"Categoría", "Unidades", "Ventas (S/)", "% de ventas"}, "temp",
                a.categorias().stream().map(c -> new Object[]{c.nombre(), c.unidades(), c.ventas(), c.porcentaje()}).toList(), 34, 14, 16, 14);
        tabla(libro, e, "Ventas por día de semana", new String[]{"Día", "Pedidos", "Ventas totales (S/)", "Promedio por día (S/)"}, "temm",
                a.diasSemana().stream().map(d -> new Object[]{d.dia(), d.pedidos(), d.total(), d.promedio()}).toList(), 16, 12, 20, 22);
        tabla(libro, e, "Horas de entrega", new String[]{"Hora", "Pedidos", "Ventas (S/)"}, "tem",
                a.horas().stream().map(h -> new Object[]{h.etiqueta(), h.pedidos(), h.ventas()}).toList(), 12, 12, 16);
        tabla(libro, e, "Tipos de pedido", new String[]{"Tipo", "Pedidos", "Ventas (S/)", "Cancelados", "% cancelación"}, "temep",
                a.tipos().stream().map(t -> new Object[]{t.tipo(), t.pedidos(), t.ventas(), t.cancelados(), t.tasaCancelacion()}).toList(), 18, 12, 16, 14, 16);
        tabla(libro, e, "Productos por agotarse", new String[]{"Producto", "Estado", "Stock", "Mínimo", "Vendidas", "Días de stock"}, "tteeed",
                a.productosEnRiesgo().stream().map(p -> new Object[]{p.nombre(), p.estado(), p.stock(), p.minimo() == null ? "—" : p.minimo(),
                        p.vendidas(), p.diasDeStock() == null ? "—" : p.diasDeStock()}).toList(), 30, 16, 10, 10, 12, 14);
        tabla(libro, e, "Sin ventas", new String[]{"Producto", "Categoría", "Stock"}, "tte",
                sinVentas(a), 32, 20, 10);
        tabla(libro, e, "Promociones", new String[]{"Promoción", "Producto regalado", "Pedidos", "Veces", "Unidades", "Costo aprox. (S/)"}, "tteeem",
                a.promociones().stream().map(p -> new Object[]{p.promocion(), p.producto(), p.pedidos(), p.veces(), p.unidades(), p.costo()}).toList(), 28, 26, 12, 10, 12, 18);
        tabla(libro, e, "Estado de materias primas", new String[]{"Materia prima", "Unidad", "Estado", "Stock", "Mínimo", "Consumo", "Consumo diario", "Días de stock"}, "tttddddd",
                a.materias().stream().map(m -> new Object[]{m.nombre(), m.unidad(), m.estado(), m.stock() == null ? "—" : m.stock(),
                        m.minimo() == null ? "—" : m.minimo(), m.consumo(), m.consumoDiario() == null ? "—" : m.consumoDiario(),
                        m.diasDeStock() == null ? "—" : m.diasDeStock()}).toList(), 26, 12, 18, 12, 12, 12, 16, 14);
        tabla(libro, e, "Proveedores", new String[]{"Proveedor", "Compras", "Total gastado (S/)", "% del gasto"}, "temp",
                proveedores(a), 34, 12, 20, 14);
        hojasCalidad(libro, e, a.calidad());
        hojaPersonalizados(libro, e, a.personalizados());
        Analisis.Clientes cl = a.clientes();
        pares(libro, e, "Clientes nuevos y recurrentes", 30, 16, List.of(
                new Object[]{"Clientes atendidos", cl.atendidos(), e.entero}, new Object[]{"Clientes nuevos (primer pedido en el periodo)", cl.nuevos(), e.entero},
                new Object[]{"Clientes recurrentes (ya habían comprado)", cl.recurrentes(), e.entero}));
        tabla(libro, e, "Clientes", new String[]{"Cliente", "Pedidos", "Total comprado (S/)", "Tipo"}, "temt",
                a.clientes().top().stream().map(t -> new Object[]{t.nombre(), t.pedidos(), t.total(), t.nuevo() ? "Nuevo" : "Recurrente"}).toList(), 30, 12, 20, 14);
        tabla(libro, e, "Entregadores", new String[]{"Entregador", "Asignados", "Entregados", "Pendientes", "% efectividad"}, "teeep",
                a.entregas().repartidores().stream().map(x -> new Object[]{x.nombre(), x.asignados(), x.entregados(), x.pendientes(), x.efectividad()}).toList(), 28, 12, 12, 12, 16);
        tabla(libro, e, "Pedidos atrasados", new String[]{"Pedido", "Fecha", "Tipo", "Cliente", "Días de retraso"}, "ettte",
                a.entregas().detalle().stream().map(x -> new Object[]{x.idPedido(), x.fecha(), x.tipo(), x.cliente(), x.diasDeRetraso()}).toList(), 10, 14, 16, 30, 16);
    }

    // ---------- Productos sin ventas y proveedores (con sus totales) ----------
    private List<Object[]> sinVentas(Analisis a) {
        List<Object[]> filas = new ArrayList<>(a.sinVentas().productos().stream()
                .map(p -> new Object[]{p.nombre(), p.categoria(), p.stock() == null ? "—" : p.stock()}).toList());
        filas.add(new Object[]{"TOTAL de productos sin ventas", "", a.sinVentas().total()});
        return filas;
    }

    private List<Object[]> proveedores(Analisis a) {
        Analisis.Gastos g = a.gastos();
        List<Object[]> filas = new ArrayList<>(g.proveedores().stream()
                .map(x -> new Object[]{x.proveedor(), x.compras(), x.total(), x.porcentaje()}).toList());
        filas.add(new Object[]{"TOTAL gastado", g.compras(), g.total(), g.proveedores().isEmpty() ? 0 : 100});
        filas.add(new Object[]{"Solicitudes todavía en camino", g.enCamino(), "", ""});
        return filas;
    }

    // ---------- Datos de MongoDB: calificaciones, comentarios y pedidos personalizados ----------
    private void hojasCalidad(XSSFWorkbook libro, Estilos e, Analisis.Calidad c) {
        if (c == null) {
            pares(libro, e, "Calidad", 38, 40, List.<Object[]>of(new Object[]{"Calificaciones", "No se pudo leer MongoDB al generar el reporte", e.normal}));
            return;
        }
        if (c.total() == 0) {
            pares(libro, e, "Calidad", 38, 40, List.<Object[]>of(new Object[]{"Calificaciones", "Sin calificaciones en el periodo", e.normal}));
            return;
        }
        List<Object[]> filas = new ArrayList<>(List.of(
                new Object[]{"Calificaciones recibidas", c.total(), e.entero},
                new Object[]{"% de pedidos entregados calificados", c.participacion(), e.porcentaje},
                new Object[]{"Promedio general (de 5)", c.promedio(), e.decimal},
                new Object[]{"Compra (de 5)", c.compra(), e.decimal},
                new Object[]{"Entrega (de 5)", c.entrega(), e.decimal},
                new Object[]{"Atención (de 5)", c.atencion(), e.decimal},
                new Object[]{"Calidad del producto (de 5)", c.calidad(), e.decimal},
                new Object[]{"Clientes que nos recomendarían", c.recomienda(), e.porcentaje},
                new Object[]{"Aspecto más débil", c.aspectoDebil() == null ? "—" : c.aspectoDebil(), e.normal}));
        for (int estrellas = 5; estrellas >= 1; estrellas--) {
            filas.add(new Object[]{estrellas + " estrellas (cantidad)", c.distribucion().get(estrellas - 1), e.entero});
        }
        pares(libro, e, "Calidad", 38, 40, filas);
        tabla(libro, e, "Comentarios", new String[]{"Pedido", "Fecha", "Estrellas", "Recomienda", "Comentario"}, "etdtt",
                c.comentarios().stream().map(x -> new Object[]{x.idPedido(), x.fecha() == null ? "" : x.fecha().substring(0, Math.min(10, x.fecha().length())),
                        x.estrellas(), x.recomienda() ? "Sí" : "No", x.texto() == null ? "" : x.texto()}).toList(), 10, 14, 12, 14, 90);
    }

    private void hojaPersonalizados(XSSFWorkbook libro, Estilos e, Analisis.Personalizados p) {
        if (p == null) {
            pares(libro, e, "Personalizados", 40, 40, List.<Object[]>of(new Object[]{"Pedidos personalizados", "No se pudo leer MongoDB al generar el reporte", e.normal}));
            return;
        }
        pares(libro, e, "Personalizados", 40, 18, List.of(
                new Object[]{"Solicitudes recibidas en el periodo", p.solicitudes(), e.entero},
                new Object[]{"Aceptadas", p.aceptadas(), e.entero},
                new Object[]{"Rechazadas", p.rechazadas(), e.entero},
                new Object[]{"Canceladas por el cliente", p.canceladas(), e.entero},
                new Object[]{"Tasa de aceptación", p.tasaAceptacion(), e.porcentaje},
                new Object[]{"Cotizado y aceptado (S/)", p.cotizado().doubleValue(), e.moneda},
                new Object[]{"Esperan respuesta (todas, sin importar el periodo)", p.sinResponder(), e.entero}));
    }

    /** Hoja de dos columnas "nombre | valor": cada fila trae { nombre, valor (número o texto), estilo del valor }. */
    private void pares(XSSFWorkbook libro, Estilos e, String nombre, int anchoNombre, int anchoValor, List<Object[]> filas) {
        Sheet hoja = libro.createSheet(nombre);
        anchos(hoja, anchoNombre, anchoValor);
        cabecera(hoja, 0, e, "Dato", "Valor");
        int fila = 1;
        for (Object[] f : filas) {
            texto(hoja, fila, 0, String.valueOf(f[0]), e.normal);
            if (f[1] instanceof Number n) {
                numero(hoja, fila, 1, n.doubleValue(), (CellStyle) f[2]);
            } else {
                texto(hoja, fila, 1, String.valueOf(f[1]), e.normal);
            }
            fila++;
        }
    }

    /** Crea una hoja con encabezado y filas. formatos: un carácter por columna (ver arriba). */
    private void tabla(XSSFWorkbook libro, Estilos e, String nombre, String[] titulos, String formatos, List<Object[]> filas, int... ancho) {
        Sheet hoja = libro.createSheet(nombre);
        anchos(hoja, ancho);
        cabecera(hoja, 0, e, titulos);
        int numeroFila = 1;
        for (Object[] datos : filas) {
            for (int col = 0; col < datos.length; col++) {
                Object valor = datos[col];
                char formato = formatos.charAt(col);
                if (valor instanceof Number n) {
                    CellStyle estilo = switch (formato) {
                        case 'm' -> e.moneda;
                        case 'p' -> e.porcentaje;
                        case 'e' -> e.entero;
                        default -> (n instanceof Integer || n instanceof Long) ? e.entero : e.decimal;
                    };
                    numero(hoja, numeroFila, col, n.doubleValue(), estilo);
                } else {
                    texto(hoja, numeroFila, col, String.valueOf(valor), e.normal);
                }
            }
            numeroFila++;
        }
        hoja.createFreezePane(0, 1);
    }

    // ---------- Utilidades de celdas ----------
    private void anchos(Sheet hoja, int... caracteres) {
        for (int i = 0; i < caracteres.length; i++) {
            hoja.setColumnWidth(i, caracteres[i] * 256);
        }
    }

    private void cabecera(Sheet hoja, int fila, Estilos e, String... titulos) {
        Row r = hoja.createRow(fila);
        for (int i = 0; i < titulos.length; i++) {
            Cell c = r.createCell(i);
            c.setCellValue(titulos[i]);
            c.setCellStyle(e.cabecera);
        }
    }

    private void fila(Sheet hoja, int fila, Estilos e, String a, String b) {
        texto(hoja, fila, 0, a, e.normal);
        texto(hoja, fila, 1, b, e.normal);
    }

    private void texto(Sheet hoja, int fila, int columna, String valor, CellStyle estilo) {
        Row r = hoja.getRow(fila) != null ? hoja.getRow(fila) : hoja.createRow(fila);
        Cell c = r.createCell(columna);
        c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    private void numero(Sheet hoja, int fila, int columna, double valor, CellStyle estilo) {
        Row r = hoja.getRow(fila) != null ? hoja.getRow(fila) : hoja.createRow(fila);
        Cell c = r.createCell(columna);
        c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    /** Estilos del libro (colores de la marca: café para encabezados). */
    private static class Estilos {
        final CellStyle titulo;
        final CellStyle cabecera;
        final CellStyle normal;
        final CellStyle moneda;
        final CellStyle entero;
        final CellStyle porcentaje;
        final CellStyle fecha;
        final CellStyle decimal;

        Estilos(XSSFWorkbook libro) {
            Font negrita = libro.createFont();
            negrita.setBold(true);
            negrita.setFontHeightInPoints((short) 14);
            Font blanca = libro.createFont();
            blanca.setBold(true);
            blanca.setColor(IndexedColors.WHITE.getIndex());

            titulo = libro.createCellStyle();
            titulo.setFont(negrita);

            XSSFCellStyle encabezado = libro.createCellStyle();
            encabezado.setFont(blanca);
            encabezado.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0x5B, (byte) 0x3A, (byte) 0x25}, null));
            encabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            encabezado.setAlignment(HorizontalAlignment.CENTER);
            cabecera = encabezado;

            normal = libro.createCellStyle();
            moneda = formato(libro, "\"S/\" #,##0.00");
            entero = formato(libro, "#,##0");
            porcentaje = formato(libro, "0.0\"%\"");
            fecha = formato(libro, "dd/mm/yyyy");
            decimal = formato(libro, "#,##0.0");
        }

        private static CellStyle formato(XSSFWorkbook libro, String patron) {
            CellStyle estilo = libro.createCellStyle();
            estilo.setDataFormat(libro.createDataFormat().getFormat(patron));
            return estilo;
        }
    }
}
