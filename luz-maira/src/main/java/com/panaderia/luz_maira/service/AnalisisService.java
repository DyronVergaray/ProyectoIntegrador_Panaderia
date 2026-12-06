package com.panaderia.luz_maira.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.panaderia.luz_maira.dao.AnalisisDAO;
import com.panaderia.luz_maira.dao.AnalisisDAO.FilaMateria;
import com.panaderia.luz_maira.dao.AnalisisDAO.FilaStock;
import com.panaderia.luz_maira.dao.AnalisisMongoDAO;
import com.panaderia.luz_maira.model.Analisis;
import com.panaderia.luz_maira.model.Analisis.Decision;
import com.panaderia.luz_maira.model.Calificacion;
import com.panaderia.luz_maira.model.Dashboard;
import com.panaderia.luz_maira.model.Personalizado;

/**
 * Arma el reporte de análisis del administrador: junta las consultas de SQL Server y MongoDB, calcula porcentajes,
 * promedios y días de stock, y al final redacta "decisiones sugeridas" con reglas simples y fáciles de leer.
 * Si una parte opcional falla (por ejemplo MongoDB apagado), esa sección queda vacía y el resto del reporte sigue funcionando.
 */
@Service
public class AnalisisService {

    private static final Logger log = LoggerFactory.getLogger(AnalisisService.class);
    private static final String[] DIAS = {"Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"};
    private static final double DIAS_STOCK_PRONTO = 7;          // menos de una semana de stock = "se agota pronto"
    private static final int MAX_FILAS = 8;                     // filas máximas de las listas cortas
    private static final int SEGUNDOS_MONGO = 4;                // MongoDB no puede dejar colgado todo el reporte

    private final AnalisisDAO dao;
    private final AnalisisMongoDAO mongo;
    private final DashboardService dashboard;
    private final ExecutorService hilos = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "analisis-mongo");
        t.setDaemon(true);
        return t;
    });

    public AnalisisService(AnalisisDAO dao, AnalisisMongoDAO mongo, DashboardService dashboard) {
        this.dao = dao;
        this.mongo = mongo;
        this.dashboard = dashboard;
    }

    public Analisis obtener(String rango, String textoDesde, String textoHasta) {
        LocalDate[] periodo = dashboard.periodo(rango, textoDesde, textoHasta);
        LocalDate desde = periodo[0];
        LocalDate hasta = periodo[1];
        int dias = (int) ChronoUnit.DAYS.between(desde, hasta) + 1;

        // ---- SQL Server ----
        AnalisisDAO.Conteo conteo = dao.conteoPedidos(desde, hasta);
        BigDecimal ventasTotal = dao.ventasTotales(desde, hasta);
        BigDecimal ventasPrevias = dao.ventasTotales(desde.minusDays(dias), desde.minusDays(1));
        List<Analisis.Categoria> categorias = categorias(desde, hasta);
        List<Analisis.DiaSemana> diasSemana = diasSemana(desde, hasta, dias);
        List<Analisis.Hora> horas = horas(desde, hasta);
        List<Analisis.Tipo> tipos = tipos(desde, hasta);
        List<Analisis.StockProducto> riesgo = productosEnRiesgo(desde, hasta, dias);
        Analisis.SinVentas sinVentas = sinVentas(desde, hasta);
        List<Analisis.UsoPromocion> promociones = opcional("promociones", () -> dao.promociones(desde, hasta)).stream()
                .map(f -> new Analisis.UsoPromocion(f.promocion(), f.producto(), f.pedidos(), f.veces(), f.unidades(), f.costo()))
                .toList();
        List<Analisis.MateriaDetalle> materias = materias(desde, hasta, dias);
        Analisis.Gastos gastos = gastos(desde, hasta);
        Analisis.Clientes clientes = clientes(desde, hasta);
        Analisis.Entregas entregas = entregas(desde, hasta);

        // ---- MongoDB (con tiempo máximo) ----
        Analisis.Calidad calidad = conMongo("calificaciones", () -> calidad(desde, hasta, conteo.entregados()));
        Analisis.Personalizados personalizados = conMongo("pedidos personalizados", () -> personalizados(desde, hasta));

        // ---- Resumen ----
        int vigentes = conteo.total() - conteo.cancelados();
        BigDecimal ticket = vigentes == 0 ? BigDecimal.ZERO : ventasTotal.divide(BigDecimal.valueOf(vigentes), 2, RoundingMode.HALF_UP);
        double cancelacion = conteo.total() == 0 ? 0 : redondear(conteo.cancelados() * 100.0 / conteo.total());
        boolean hayCalidad = calidad != null && calidad.total() > 0;
        Double gastoSobreVentas = ventasTotal.signum() == 0 ? null : redondear(gastos.total().doubleValue() / ventasTotal.doubleValue() * 100);
        Analisis.Resumen resumen = new Analisis.Resumen(ventasTotal, vigentes, ticket, conteo.cancelados(), cancelacion,
                hayCalidad ? calidad.promedio() : null, hayCalidad ? calidad.recomienda() : null,
                gastos.total(), gastoSobreVentas, entregas.atrasados());

        List<Decision> decisiones = decisiones(resumen, ventasTotal, ventasPrevias, categorias, diasSemana, horas, riesgo,
                sinVentas, promociones, materias, calidad, clientes, entregas, personalizados, dias);

        return new Analisis(new Dashboard.Rango(desde.toString(), hasta.toString(), dias), resumen, decisiones, categorias,
                diasSemana, horas, tipos, riesgo, sinVentas, promociones, materias, gastos, calidad, clientes, entregas,
                personalizados);
    }

    // =====================================================================
    // Ventas
    // =====================================================================
    private List<Analisis.Categoria> categorias(LocalDate desde, LocalDate hasta) {
        List<AnalisisDAO.FilaCategoria> filas = dao.categorias(desde, hasta);
        double total = filas.stream().mapToDouble(f -> f.ventas().doubleValue()).sum();
        return filas.stream().map(f -> new Analisis.Categoria(nombreCategoria(f.nombre()), f.unidades(), f.ventas(),
                total == 0 ? 0 : redondear(f.ventas().doubleValue() / total * 100))).toList();
    }

    /** La categoría técnica de la baja lógica también guarda los pedidos personalizados: se muestra con un nombre claro. */
    private String nombreCategoria(String nombre) {
        return "Producto eliminado".equals(nombre) ? "Personalizados y descontinuados" : nombre;
    }

    /** Promedio de ventas de cada día de la semana (siempre 7 filas, de lunes a domingo). */
    private List<Analisis.DiaSemana> diasSemana(LocalDate desde, LocalDate hasta, int totalDias) {
        int[] veces = new int[7];                                   // cuántas veces cae cada día de la semana en el periodo
        for (LocalDate d = desde; !d.isAfter(hasta); d = d.plusDays(1)) {
            veces[d.getDayOfWeek().getValue() - 1]++;
        }
        BigDecimal[] total = new BigDecimal[7];
        int[] pedidos = new int[7];
        for (int i = 0; i < 7; i++) {
            total[i] = BigDecimal.ZERO;
        }
        for (AnalisisDAO.FilaDia f : dao.diasSemana(desde, hasta)) {
            total[f.diaSemana()] = f.ventas();
            pedidos[f.diaSemana()] = f.pedidos();
        }
        int mejor = -1;
        BigDecimal mayor = BigDecimal.ZERO;
        BigDecimal[] promedio = new BigDecimal[7];
        for (int i = 0; i < 7; i++) {
            promedio[i] = veces[i] == 0 ? BigDecimal.ZERO : total[i].divide(BigDecimal.valueOf(veces[i]), 2, RoundingMode.HALF_UP);
            if (promedio[i].compareTo(mayor) > 0) {
                mayor = promedio[i];
                mejor = i;
            }
        }
        List<Analisis.DiaSemana> lista = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            lista.add(new Analisis.DiaSemana(DIAS[i], promedio[i], total[i], pedidos[i], i == mejor));
        }
        return lista;
    }

    private List<Analisis.Hora> horas(LocalDate desde, LocalDate hasta) {
        return dao.horas(desde, hasta).stream().map(f -> new Analisis.Hora(f.hora(),
                String.format("%02d:00", f.hora()), f.pedidos(), f.ventas())).toList();
    }

    private List<Analisis.Tipo> tipos(LocalDate desde, LocalDate hasta) {
        return dao.tipos(desde, hasta).stream().map(f -> new Analisis.Tipo(f.tipo(), f.pedidos(), f.ventas(), f.cancelados(),
                f.pedidos() == 0 ? 0 : redondear(f.cancelados() * 100.0 / f.pedidos()))).toList();
    }

    // =====================================================================
    // Productos
    // =====================================================================
    /** Productos agotados, bajo su mínimo o que (al ritmo de venta del periodo) se agotan en menos de una semana. */
    private List<Analisis.StockProducto> productosEnRiesgo(LocalDate desde, LocalDate hasta, int dias) {
        List<Analisis.StockProducto> lista = new ArrayList<>();
        for (FilaStock f : dao.stockProductos(desde, hasta)) {
            double porDia = f.vendidas() / (double) Math.max(dias, 1);
            Double diasDeStock = porDia <= 0 ? null : redondear(f.stock() / porDia);
            String estado = null;
            if (f.stock() <= 0) {
                estado = "Agotado";
            } else if (f.minimo() != null && f.stock() <= f.minimo()) {
                estado = "Bajo mínimo";
            } else if (diasDeStock != null && diasDeStock < DIAS_STOCK_PRONTO) {
                estado = "Se agota pronto";
            }
            if (estado != null) {
                lista.add(new Analisis.StockProducto(f.nombre(), f.stock(), f.minimo(), f.vendidas(), diasDeStock, estado));
            }
        }
        lista.sort(Comparator.comparingInt((Analisis.StockProducto p) -> gravedad(p.estado()))
                .thenComparing(p -> p.diasDeStock() == null ? 9999 : p.diasDeStock()));
        return lista.size() > MAX_FILAS ? lista.subList(0, MAX_FILAS) : lista;
    }

    private Analisis.SinVentas sinVentas(LocalDate desde, LocalDate hasta) {
        List<AnalisisDAO.FilaQuieto> filas = dao.sinVentas(desde, hasta);
        List<Analisis.ProductoQuieto> primeros = filas.stream().limit(10)
                .map(f -> new Analisis.ProductoQuieto(f.nombre(), f.categoria(), f.stock())).toList();
        return new Analisis.SinVentas(filas.size(), primeros);
    }

    // =====================================================================
    // Materias primas y proveedores
    // =====================================================================
    private List<Analisis.MateriaDetalle> materias(LocalDate desde, LocalDate hasta, int dias) {
        List<Analisis.MateriaDetalle> lista = new ArrayList<>();
        for (FilaMateria m : dao.materias(desde, hasta)) {
            double porDia = m.consumo().doubleValue() / Math.max(dias, 1);
            Double diasDeStock = porDia <= 0 || m.stock() == null ? null : redondear(m.stock().doubleValue() / porDia);
            String estado = "Normal";
            if (m.stock() != null && m.stock().signum() <= 0) {
                estado = "Agotada";
            } else if (m.stock() != null && m.minimo() != null && m.stock().compareTo(m.minimo()) <= 0) {
                estado = "Bajo mínimo";
            } else if (diasDeStock != null && diasDeStock < DIAS_STOCK_PRONTO) {
                estado = "Se agota pronto";
            } else if (m.consumo().signum() == 0) {
                estado = "Sin movimiento";
            }
            lista.add(new Analisis.MateriaDetalle(m.nombre(), m.unidad(), m.consumo(), m.stock(), m.minimo(),
                    porDia <= 0 ? null : redondear(porDia), diasDeStock, estado));
        }
        lista.sort(Comparator.comparingInt((Analisis.MateriaDetalle m) -> gravedad(m.estado()))
                .thenComparing(m -> m.diasDeStock() == null ? 9999 : m.diasDeStock())
                .thenComparing(Comparator.comparing(Analisis.MateriaDetalle::consumo).reversed()));
        return lista;
    }

    /** Orden de urgencia: 0 = lo más grave. */
    private int gravedad(String estado) {
        return switch (estado) {
            case "Agotado", "Agotada" -> 0;
            case "Bajo mínimo" -> 1;
            case "Se agota pronto" -> 2;
            case "Normal" -> 3;
            default -> 4;
        };
    }

    /** Suma lo gastado por proveedor: solicitudes de materia prima + productos terminados que ingresaron. */
    private Analisis.Gastos gastos(LocalDate desde, LocalDate hasta) {
        Map<String, BigDecimal> total = new LinkedHashMap<>();
        Map<String, Integer> compras = new LinkedHashMap<>();
        int enCamino = 0;
        List<AnalisisDAO.FilaGasto> filas = new ArrayList<>(opcional("solicitudes a proveedores", () -> dao.gastoSolicitudes(desde, hasta)));
        filas.addAll(opcional("ingresos de productos", () -> dao.gastoIngresos(desde, hasta)));
        for (AnalisisDAO.FilaGasto f : filas) {
            total.merge(f.proveedor(), f.total() == null ? BigDecimal.ZERO : f.total(), BigDecimal::add);
            compras.merge(f.proveedor(), f.compras(), Integer::sum);
            enCamino += f.enCamino();
        }
        BigDecimal suma = total.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Analisis.GastoProveedor> proveedores = total.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .map(e -> new Analisis.GastoProveedor(e.getKey(), compras.get(e.getKey()), e.getValue(),
                        suma.signum() == 0 ? 0 : redondear(e.getValue().doubleValue() / suma.doubleValue() * 100)))
                .toList();
        return new Analisis.Gastos(suma, compras.values().stream().mapToInt(Integer::intValue).sum(), enCamino, proveedores);
    }

    // =====================================================================
    // Clientes y entregas
    // =====================================================================
    private Analisis.Clientes clientes(LocalDate desde, LocalDate hasta) {
        List<AnalisisDAO.FilaCliente> filas = dao.clientes(desde, hasta);
        int nuevos = (int) filas.stream().filter(AnalisisDAO.FilaCliente::nuevo).count();
        List<Analisis.TopCliente> top = filas.stream().limit(5)
                .map(f -> new Analisis.TopCliente(f.nombre(), f.pedidos(), f.total(), f.nuevo())).toList();
        return new Analisis.Clientes(filas.size(), nuevos, filas.size() - nuevos, top);
    }

    private Analisis.Entregas entregas(LocalDate desde, LocalDate hasta) {
        List<Analisis.Repartidor> repartidores = dao.repartidores(desde, hasta).stream()
                .map(f -> new Analisis.Repartidor(f.nombre(), f.asignados(), f.entregados(), f.pendientes(),
                        f.asignados() == 0 ? 0 : redondear(f.entregados() * 100.0 / f.asignados()))).toList();
        List<AnalisisDAO.FilaAtraso> atrasados = dao.atrasados();
        List<Analisis.Atrasado> detalle = atrasados.stream().limit(MAX_FILAS)
                .map(f -> new Analisis.Atrasado(f.idPedido(), f.fecha(), f.tipo(), f.cliente(), f.dias())).toList();
        return new Analisis.Entregas(repartidores, atrasados.size(), detalle);
    }

    // =====================================================================
    // MongoDB: calificaciones y pedidos personalizados
    // =====================================================================
    private Analisis.Calidad calidad(LocalDate desde, LocalDate hasta, int entregados) {
        List<Calificacion> lista = mongo.calificaciones(desde.toString(), hasta.plusDays(1).toString());
        int n = lista.size();
        if (n == 0) {
            return new Analisis.Calidad(0, 0, 0, 0, 0, 0, 0, 0, null, List.of(0, 0, 0, 0, 0), List.of());
        }
        double compra = lista.stream().mapToInt(Calificacion::compra).average().orElse(0);
        double entrega = lista.stream().mapToInt(Calificacion::entrega).average().orElse(0);
        double atencion = lista.stream().mapToInt(Calificacion::atencion).average().orElse(0);
        double producto = lista.stream().mapToInt(Calificacion::calidad).average().orElse(0);
        int[] estrellas = new int[5];
        for (Calificacion c : lista) {
            long nota = Math.round((c.compra() + c.entrega() + c.atencion() + c.calidad()) / 4.0);
            estrellas[(int) Math.min(5, Math.max(1, nota)) - 1]++;
        }
        double minimo = Math.min(Math.min(compra, entrega), Math.min(atencion, producto));
        String debil = minimo == compra ? "la compra" : minimo == entrega ? "la entrega"
                : minimo == atencion ? "la atención" : "la calidad del producto";
        List<Analisis.Comentario> comentarios = lista.stream()
                .filter(c -> c.comentario() != null && !c.comentario().isBlank()).limit(6)
                .map(c -> new Analisis.Comentario(c.idPedido(), redondear((c.compra() + c.entrega() + c.atencion() + c.calidad()) / 4.0),
                        c.recomienda(), c.comentario(), c.fecha())).toList();
        double recomienda = lista.stream().filter(Calificacion::recomienda).count() * 100.0 / n;
        return new Analisis.Calidad(n, entregados == 0 ? 0 : Math.min(100, redondear(n * 100.0 / entregados)),
                redondear((compra + entrega + atencion + producto) / 4), redondear(compra), redondear(entrega),
                redondear(atencion), redondear(producto), redondear(recomienda), debil,
                List.of(estrellas[0], estrellas[1], estrellas[2], estrellas[3], estrellas[4]), comentarios);
    }

    private Analisis.Personalizados personalizados(LocalDate desde, LocalDate hasta) {
        List<Personalizado> lista = mongo.personalizados(desde.toString(), hasta.plusDays(1).toString());
        int aceptadas = 0;
        int rechazadas = 0;
        int canceladas = 0;
        BigDecimal cotizado = BigDecimal.ZERO;
        for (Personalizado p : lista) {
            switch (p.estado()) {
                case Personalizado.ACEPTADA -> {
                    aceptadas++;
                    cotizado = cotizado.add(p.precio() == null ? BigDecimal.ZERO : BigDecimal.valueOf(p.precio()));
                }
                case Personalizado.RECHAZADA -> rechazadas++;
                case Personalizado.CANCELADA -> canceladas++;
                default -> { }
            }
        }
        int decididas = aceptadas + rechazadas;                  // la tasa se mide sobre las que el administrador ya respondió
        return new Analisis.Personalizados(lista.size(), aceptadas, rechazadas, canceladas, (int) mongo.sinResponder(),
                decididas == 0 ? 0 : redondear(aceptadas * 100.0 / decididas), cotizado);
    }

    // =====================================================================
    // Decisiones sugeridas (reglas simples: cada una es un "si pasa esto, avisa")
    // =====================================================================
    private List<Decision> decisiones(Analisis.Resumen r, BigDecimal ventas, BigDecimal previas, List<Analisis.Categoria> categorias,
                                      List<Analisis.DiaSemana> dias, List<Analisis.Hora> horas, List<Analisis.StockProducto> riesgo,
                                      Analisis.SinVentas sinVentas, List<Analisis.UsoPromocion> promos, List<Analisis.MateriaDetalle> materias,
                                      Analisis.Calidad calidad, Analisis.Clientes clientes, Analisis.Entregas entregas,
                                      Analisis.Personalizados personalizados, int totalDias) {
        List<Decision> lista = new ArrayList<>();

        // --- Urgente: operación de hoy ---
        if (entregas.atrasados() > 0) {
            Analisis.Atrasado peor = entregas.detalle().get(0);
            lista.add(new Decision("alta", entregas.atrasados() + (entregas.atrasados() == 1 ? " pedido atrasado" : " pedidos atrasados"),
                    "Siguen pendientes con fecha de entrega vencida. El más antiguo es el #" + peor.idPedido() + " ("
                            + peor.diasDeRetraso() + (peor.diasDeRetraso() == 1 ? " día" : " días") + " de retraso). Revisa con el despachador.", null));
        }
        if (personalizados != null && personalizados.sinResponder() > 0) {
            lista.add(new Decision("alta", personalizados.sinResponder() + " pedido(s) personalizado(s) sin responder",
                    "Hay clientes esperando tu cotización. Responder rápido aumenta la probabilidad de que acepten.", "admin-solicitudes.html"));
        }
        List<String> criticas = materias.stream().filter(m -> gravedad(m.estado()) <= 1).map(Analisis.MateriaDetalle::nombre).toList();
        if (!criticas.isEmpty()) {
            lista.add(new Decision("alta", "Reponer materias primas", unir(criticas) + " llegó al mínimo o se agotó.", "almacen-solicitudes.html"));
        }
        List<String> proximas = materias.stream().filter(m -> "Se agota pronto".equals(m.estado())).map(Analisis.MateriaDetalle::nombre).toList();
        if (!proximas.isEmpty()) {
            lista.add(new Decision("media", "Materias que se agotan en menos de una semana",
                    unir(proximas) + ": al ritmo de consumo del periodo no alcanzarán para 7 días. Conviene solicitarlas con tiempo.", "almacen-solicitudes.html"));
        }
        List<String> sinStock = riesgo.stream().filter(p -> gravedad(p.estado()) <= 1).map(Analisis.StockProducto::nombre).toList();
        if (!sinStock.isEmpty()) {
            lista.add(new Decision("alta", "Productos agotados o bajo su mínimo", unir(sinStock) + ". Si se agotan, dejan de aparecer en el catálogo.", "almacen-productos.html"));
        }

        // --- Ventas ---
        if (previas.signum() > 0) {
            double variacion = (ventas.doubleValue() - previas.doubleValue()) / previas.doubleValue() * 100;
            if (variacion <= -10) {
                lista.add(new Decision("media", "Las ventas bajaron " + redondear(Math.abs(variacion)) + "%",
                        "Frente al periodo anterior de igual duración. Revisa si hubo días sin producción, productos agotados o una promoción que terminó.", null));
            } else if (variacion >= 10) {
                lista.add(new Decision("info", "Las ventas subieron " + redondear(variacion) + "%",
                        "Frente al periodo anterior. Asegúrate de tener materias primas suficientes para sostener el ritmo.", null));
            }
        }
        Analisis.DiaSemana mejor = dias.stream().max(Comparator.comparing(Analisis.DiaSemana::promedio)).orElse(null);
        Analisis.DiaSemana flojo = dias.stream().filter(d -> d.total().signum() > 0).min(Comparator.comparing(Analisis.DiaSemana::promedio)).orElse(null);
        if (mejor != null && flojo != null && mejor != flojo && mejor.promedio().signum() > 0) {
            lista.add(new Decision("info", "Tu mejor día es " + mejor.dia().toLowerCase(),
                    "Vende en promedio " + soles(mejor.promedio()) + " frente a " + soles(flojo.promedio()) + " del " + flojo.dia().toLowerCase()
                            + ". Refuerza producción y personal en los días fuertes y prueba una promoción en el más flojo.", null));
        }
        horas.stream().max(Comparator.comparingInt(Analisis.Hora::pedidos)).ifPresent(h -> {
            if (h.pedidos() > 0) {
                lista.add(new Decision("info", "Hora de mayor demanda: " + h.etiqueta(),
                        h.pedidos() + " pedidos piden recibir su compra a esa hora. Ten el horneado listo antes.", null));
            }
        });
        if (!categorias.isEmpty() && categorias.get(0).porcentaje() >= 40) {
            lista.add(new Decision("info", categorias.get(0).nombre() + " concentra el " + categorias.get(0).porcentaje() + "% de las ventas",
                    "Una sola categoría sostiene gran parte del negocio. Considera impulsar las demás con combos o promociones.", null));
        }
        if (r.tasaCancelacion() >= 15 && r.cancelados() >= 2) {
            lista.add(new Decision("media", "Cancelaciones altas: " + r.tasaCancelacion() + "%",
                    r.cancelados() + " pedidos cancelados en el periodo. Revisa el detalle por tipo de pedido para ver dónde se pierden ventas.", null));
        }

        // --- Productos ---
        if (sinVentas.total() > 0) {
            lista.add(new Decision("media", sinVentas.total() + " productos sin ventas en el periodo",
                    "Por ejemplo " + unir(sinVentas.productos().stream().limit(3).map(Analisis.ProductoQuieto::nombre).toList())
                            + ". Considera una promoción, mejor foto/descripción o retirarlos del catálogo.", "admin-productos.html"));
        }
        if (!promos.isEmpty()) {
            Analisis.UsoPromocion p = promos.get(0);
            lista.add(new Decision("info", "Promoción más usada: " + p.promocion(),
                    "Se aplicó en " + p.pedidos() + " pedido(s) y regaló " + p.unidades() + " u. de " + p.producto()
                            + " (costo aprox. " + soles(p.costo()) + "). Compáralo con lo que vendió en esos pedidos.", "admin-promociones.html"));
        }

        // --- Calidad del servicio ---
        if (calidad != null && calidad.total() > 0) {
            if (calidad.promedio() < 3.5) {
                lista.add(new Decision("alta", "Calificación baja: " + calidad.promedio() + " de 5",
                        "Los clientes están poco satisfechos. El aspecto más débil es " + calidad.aspectoDebil() + ". Lee los comentarios en la pestaña Calidad.", null));
            } else if (Math.min(Math.min(calidad.compra(), calidad.entrega()), Math.min(calidad.atencion(), calidad.calidad())) < 4) {
                lista.add(new Decision("media", "Mejorar " + calidad.aspectoDebil(),
                        "Es el aspecto peor calificado por los clientes (promedio general " + calidad.promedio() + " de 5).", null));
            }
            if (calidad.recomienda() < 80) {
                lista.add(new Decision("media", "Solo " + calidad.recomienda() + "% de clientes nos recomendaría",
                        "Menos de 8 de cada 10 clientes recomienda la panadería. Revisa los comentarios para entender por qué.", null));
            }
        }
        if (calidad != null && calidad.total() > 0 && calidad.participacion() < 20) {
            lista.add(new Decision("info", "Pocos clientes califican (" + calidad.participacion() + "%)",
                    "Con pocas calificaciones el promedio es poco confiable. Anima a los clientes a calificar al recibir su pedido.", null));
        }

        // --- Clientes y costos ---
        if (clientes.atendidos() >= 5 && clientes.recurrentes() * 100.0 / clientes.atendidos() < 30) {
            lista.add(new Decision("info", "Pocos clientes vuelven a comprar",
                    "Solo " + clientes.recurrentes() + " de " + clientes.atendidos() + " clientes ya habían comprado antes. Una promoción de fidelización puede ayudar.", "admin-promociones.html"));
        }
        if (r.gastoSobreVentas() != null && r.gastoSobreVentas() > 60) {
            lista.add(new Decision("media", "Lo gastado en proveedores es " + r.gastoSobreVentas() + "% de las ventas",
                    "Compraste " + soles(r.gastoProveedores()) + " a proveedores. Verifica que no estés acumulando más insumos de los que consumes.", null));
        }

        if (lista.isEmpty()) {
            lista.add(new Decision("info", "Todo en orden", "No hay alertas en el periodo elegido.", null));
        }
        lista.sort(Comparator.comparingInt((Decision d) -> switch (d.nivel()) { case "alta" -> 0; case "media" -> 1; default -> 2; }));
        return lista.size() > 9 ? lista.subList(0, 9) : lista;
    }

    // =====================================================================
    // Utilidades
    // =====================================================================
    /** Ejecuta una consulta opcional: si falla (tabla que aún no existe, por ejemplo) devuelve lista vacía y lo anota en el log. */
    private <T> List<T> opcional(String que, Supplier<List<T>> consulta) {
        try {
            return consulta.get();
        } catch (Exception e) {
            log.warn("Reporte de análisis: no se pudo leer {} ({})", que, e.getMessage());
            return List.of();
        }
    }

    /** Ejecuta una lectura de MongoDB con tiempo máximo; si no responde, esa sección queda en null. */
    private <T> T conMongo(String que, Callable<T> tarea) {
        Future<T> futuro = hilos.submit(tarea);
        try {
            return futuro.get(SEGUNDOS_MONGO, TimeUnit.SECONDS);
        } catch (Exception e) {
            futuro.cancel(true);
            log.warn("Reporte de análisis: no se pudo leer {} de MongoDB ({})", que, e.getMessage());
            return null;
        }
    }

    private String unir(List<String> nombres) {
        List<String> primeros = nombres.size() > 4 ? nombres.subList(0, 4) : nombres;
        return String.join(", ", primeros) + (nombres.size() > 4 ? " y " + (nombres.size() - 4) + " más" : "");
    }

    private String soles(BigDecimal monto) {
        return String.format(Locale.US, "S/ %.2f", monto);
    }

    private double redondear(double valor) {
        return BigDecimal.valueOf(valor).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
