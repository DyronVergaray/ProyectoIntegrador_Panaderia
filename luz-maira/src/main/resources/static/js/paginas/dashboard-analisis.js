/* ===== Reportes de análisis del dashboard (ventas, stock, calidad, clientes, entregas y personalizados) =====
   Pide /api/dashboard/analisis (solo depende del periodo elegido) y dibuja los paneles con gráficos hechos en CSS.
   dashboard.js lo llama cada vez que cambia el periodo. */
const Analisis = (function () {
    const UNIDADES = { Kilogramo: "kg", Gramo: "g", Litro: "L", Unidad: "u" };
    const ABREV = { Lunes: "Lun", Martes: "Mar", Miércoles: "Mié", Jueves: "Jue", Viernes: "Vie", Sábado: "Sáb", Domingo: "Dom" };
    const el = (id) => document.getElementById(id);
    let ultima = "";          // última consulta cargada (si no cambió, no se vuelve a pedir)
    let datos = null;

    async function cargar(consulta) {
        if (consulta === ultima && datos) { return; }
        ultima = consulta;
        try {
            datos = await api("/api/dashboard/analisis?" + consulta);
            dibujar();
        } catch (e) {
            ultima = "";
            const d = el("categorias");
            if (d) { UI.estado(d, "No se pudieron cargar los reportes: " + e.message); }
        }
    }

    function dibujar() {
        indicadores();
        categorias();
        diasSemana();
        tipos();
        horas();
        productosEnRiesgo();
        sinVentas();
        promociones();
        materias();
        gastos();
        entregas();
        personalizados();
        calidad();
        clientes();
    }

    // ---------- Utilidades ----------
    const estrellas = (n) => "★".repeat(Math.round(n)) + "☆".repeat(5 - Math.round(n));
    const unidad = (u) => UNIDADES[u] || u;
    const num = (n) => (n === null || n === undefined) ? "—" : Number(n).toLocaleString("es-PE", { maximumFractionDigits: 1 });

    function vacio(contenedor, texto) { UI.estado(contenedor, texto); }

    // Fila con barra horizontal: etiqueta a la izquierda, valor a la derecha y barra proporcional debajo
    function filaBarra(etiqueta, valor, porcentaje, clase) {
        return h("div", { class: "fila-barra" },
            h("p", {}, h("span", { texto: etiqueta }), h("strong", { texto: valor })),
            h("div", { class: "pista" }, h("i", { class: clase || "", style: "width:" + Math.max(2, Math.min(100, porcentaje)) + "%" })));
    }

    function tabla(titulos, filas) {
        return h("table", { class: "tabla-mini" },
            h("thead", {}, h("tr", {}, titulos.map((t) => h("th", { texto: t })))),
            h("tbody", {}, filas.map((f) => h("tr", {}, f.map((c) => h("td", {}, c))))));
    }

    // Etiqueta de estado con color según gravedad
    function etiqueta(estado) {
        const clase = ["Agotado", "Agotada"].includes(estado) ? "e-rojo" : estado === "Bajo mínimo" ? "e-naranja"
            : estado === "Se agota pronto" ? "e-amarillo" : estado === "Sin movimiento" ? "e-gris" : "e-verde";
        return h("span", { class: "etq " + clase, texto: estado });
    }

    // ---------- Indicadores extra ----------
    function indicadores() {
        const r = datos.resumen;
        el("kx-ticket").innerText = UI.soles(r.ticketPromedio);
        el("kx-ticket-sub").innerText = "por pedido (" + r.pedidos + " pedidos)";
        el("kx-cancel").innerText = r.tasaCancelacion + "%";
        el("kx-cancel-sub").innerText = r.cancelados + " pedido(s) cancelado(s)";
        el("kx-calif").innerText = r.calificacion == null ? "—" : r.calificacion + " / 5";
        el("kx-calif-sub").innerText = r.recomienda == null ? "Aún sin calificaciones" : r.recomienda + "% nos recomienda";
        el("kx-gasto").innerText = UI.soles(r.gastoProveedores);
        el("kx-gasto-sub").innerText = r.gastoSobreVentas == null ? "Sin ventas para comparar" : r.gastoSobreVentas + "% de las ventas";
        el("kx-atraso").innerText = r.atrasados;
        el("kx-atraso-sub").innerText = r.atrasados === 0 ? "Todo al día" : "pendientes con fecha vencida";
        el("kx-atraso").className = r.atrasados > 0 ? "kpi-alerta" : "";
    }

    // ---------- Ventas ----------
    function categorias() {
        const c = datos.categorias;
        if (!c.length) { vacio(el("categorias"), "Sin ventas en el periodo."); return; }
        const maximo = Math.max(...c.map((x) => Number(x.ventas)));
        el("categorias").replaceChildren(...c.map((x) => filaBarra(x.nombre, UI.soles(x.ventas) + " · " + x.porcentaje + "%",
            Number(x.ventas) / maximo * 100)));
    }

    function columnas(contenedor, items) {
        // items: { etiqueta, pie, valor, titulo, destacada }
        const maximo = Math.max(1, ...items.map((i) => i.valor));
        contenedor.replaceChildren(h("div", { class: "cols" }, items.map((i) => h("div", { class: "col" + (i.destacada ? " top" : ""), title: i.titulo },
            h("span", { class: "col-valor", texto: i.pie }),
            h("div", { class: "col-barra" }, h("i", { style: "height:" + Math.max(3, Math.round(i.valor / maximo * 100)) + "%" })),
            h("span", { class: "col-etq", texto: i.etiqueta })))));
    }

    function diasSemana() {
        columnas(el("dias-semana"), datos.diasSemana.map((d) => ({
            etiqueta: ABREV[d.dia], pie: Number(d.promedio) ? "S/ " + Math.round(d.promedio) : "–", valor: Number(d.promedio),
            titulo: d.dia + ": promedio " + UI.soles(d.promedio) + " (" + d.pedidos + " pedidos)", destacada: d.mejor && Number(d.promedio) > 0 })));
    }

    function tipos() {
        if (!datos.tipos.length) { vacio(el("tipos"), "Sin pedidos en el periodo."); return; }
        el("tipos").replaceChildren(tabla(["Tipo", "Pedidos", "Ventas", "Cancelados"], datos.tipos.map((t) => [t.tipo, t.pedidos,
            UI.soles(t.ventas), t.cancelados + " (" + t.tasaCancelacion + "%)"])));
    }

    // ---------- Pedidos ----------
    function horas() {
        const h2 = datos.horas;
        if (!h2.length) { vacio(el("horas"), "Sin pedidos en el periodo."); return; }
        const porHora = {};
        h2.forEach((x) => { porHora[x.hora] = x; });
        const desde = Math.min(...h2.map((x) => x.hora));
        const hasta = Math.max(...h2.map((x) => x.hora));
        const maximo = Math.max(...h2.map((x) => x.pedidos));
        const items = [];
        for (let i = desde; i <= hasta; i++) {
            const x = porHora[i];
            items.push({ etiqueta: String(i).padStart(2, "0"), pie: x ? x.pedidos : "–", valor: x ? x.pedidos : 0,
                titulo: String(i).padStart(2, "0") + ":00 · " + (x ? x.pedidos + " pedidos · " + UI.soles(x.ventas) : "sin pedidos"),
                destacada: x && x.pedidos === maximo });
        }
        columnas(el("horas"), items);
    }

    function entregas() {
        const e = datos.entregas;
        const partes = [];
        if (e.repartidores.length) {
            partes.push(tabla(["Entregador", "Asignados", "Entregados", "Pendientes", "Efectividad"], e.repartidores.map((r) =>
                [r.nombre, r.asignados, r.entregados, r.pendientes, r.efectividad + "%"])));
        } else {
            partes.push(h("p", { class: "vacio", texto: "Sin entregas asignadas en el periodo." }));
        }
        if (e.atrasados > 0) {
            partes.push(h("div", { class: "alerta" }, h("span", { texto: "⚠" }), h("div", {},
                h("strong", { texto: e.atrasados + " pedido(s) atrasado(s)" }),
                ...e.detalle.map((a) => h("div", { texto: "#" + a.idPedido + " · " + a.cliente + " · " + a.tipo + " · " + a.diasDeRetraso + " día(s) de retraso" })))));
        }
        el("entregas").replaceChildren(...partes);
    }

    function personalizados() {
        const p = datos.personalizados;
        if (!p) { vacio(el("personalizados"), "No se pudo leer MongoDB en este momento."); return; }
        el("personalizados").replaceChildren(
            h("div", { class: "mini-kpis" },
                miniKpi(p.solicitudes, "solicitudes"), miniKpi(p.aceptadas, "aceptadas"), miniKpi(p.rechazadas, "rechazadas"),
                miniKpi(p.canceladas, "canceladas")),
            h("p", { class: "dato", texto: "Tasa de aceptación: " + p.tasaAceptacion + "% · Cotizado y aceptado: " + UI.soles(p.cotizado) }),
            p.sinResponder > 0 ? h("div", { class: "alerta" }, h("span", { texto: "⚠" }),
                h("div", {}, h("strong", { texto: p.sinResponder + " solicitud(es) esperan tu respuesta" }),
                    h("a", { href: "admin-solicitudes.html", texto: "Responder →" }))) : h("p", { class: "dato", texto: "No hay solicitudes pendientes de respuesta." }));
    }

    function miniKpi(valor, texto) {
        return h("div", { class: "mini-kpi" }, h("strong", { texto: valor }), h("small", { texto: texto }));
    }

    // ---------- Producción ----------
    function productosEnRiesgo() {
        const p = datos.productosEnRiesgo;
        if (!p.length) { vacio(el("riesgo"), "Ningún producto en riesgo de agotarse."); return; }
        el("riesgo").replaceChildren(tabla(["Producto", "Estado", "Stock", "Días de stock"], p.map((x) =>
            [x.nombre, etiqueta(x.estado), x.stock + (x.minimo != null ? " (mín. " + x.minimo + ")" : ""),
                x.diasDeStock == null ? "—" : num(x.diasDeStock)])));
    }

    function sinVentas() {
        const s = datos.sinVentas;
        if (!s.total) { vacio(el("sin-ventas"), "Todos los productos tuvieron ventas."); return; }
        el("sin-ventas").replaceChildren(
            h("p", { class: "dato", texto: s.total + " producto(s) sin una sola venta en el periodo:" }),
            tabla(["Producto", "Categoría", "Stock"], s.productos.map((x) => [x.nombre, x.categoria, x.stock == null ? "—" : x.stock])),
            s.total > s.productos.length ? h("p", { class: "dato", texto: "y " + (s.total - s.productos.length) + " más…" }) : null);
    }

    function promociones() {
        const p = datos.promociones;
        if (!p.length) { vacio(el("promos"), "Ninguna promoción se aplicó en el periodo."); return; }
        el("promos").replaceChildren(tabla(["Promoción", "Regalo", "Pedidos", "Unidades", "Costo aprox."], p.map((x) =>
            [x.promocion, x.producto, x.pedidos, x.unidades, UI.soles(x.costo)])));
    }

    // ---------- Inventario ----------
    function materias() {
        const m = datos.materias;
        if (!m.length) { vacio(el("materias-detalle"), "No hay materias primas registradas."); return; }
        el("materias-detalle").replaceChildren(tabla(["Materia prima", "Estado", "Stock", "Mínimo", "Consumo", "Por día", "Días de stock"], m.map((x) => {
            const u = unidad(x.unidad);
            return [x.nombre, etiqueta(x.estado), num(x.stock) + " " + u, x.minimo == null ? "—" : num(x.minimo) + " " + u,
                num(x.consumo) + " " + u, x.consumoDiario == null ? "—" : num(x.consumoDiario) + " " + u,
                x.diasDeStock == null ? "—" : num(x.diasDeStock)];
        })));
    }

    function gastos() {
        const g = datos.gastos;
        const partes = [h("p", { class: "grande-dato" }, UI.soles(g.total), h("small", { texto: " en " + g.compras + " compra(s)" }))];
        if (g.enCamino > 0) { partes.push(h("p", { class: "dato", texto: g.enCamino + " solicitud(es) todavía en camino." })); }
        if (!g.proveedores.length) { partes.push(h("p", { class: "vacio", texto: "Sin compras a proveedores en el periodo." })); }
        g.proveedores.forEach((p) => partes.push(filaBarra(p.proveedor, UI.soles(p.total) + " · " + p.porcentaje + "%", p.porcentaje)));
        el("gastos").replaceChildren(...partes);
    }

    // ---------- Calidad (MongoDB) ----------
    function calidad() {
        const c = datos.calidad;
        const resumen = el("calidad-resumen");
        const comentarios = el("calidad-comentarios");
        if (!c) { vacio(resumen, "No se pudo leer MongoDB en este momento."); vacio(comentarios, "—"); return; }
        if (!c.total) {
            vacio(resumen, "Aún no hay calificaciones en este periodo. Los clientes califican desde su historial cuando el pedido está entregado.");
            vacio(comentarios, "Sin comentarios.");
            return;
        }
        const maxDist = Math.max(1, ...c.distribucion);
        resumen.replaceChildren(
            h("div", { class: "calif-grande" }, h("strong", { texto: c.promedio }), h("span", { texto: " / 5" }),
                h("div", { class: "estrellas", texto: estrellas(c.promedio) }),
                h("small", { texto: c.total + " calificación(es) · " + c.participacion + "% de los pedidos entregados" })),
            filaBarra("Compra", c.compra + " / 5", c.compra / 5 * 100),
            filaBarra("Entrega", c.entrega + " / 5", c.entrega / 5 * 100),
            filaBarra("Atención", c.atencion + " / 5", c.atencion / 5 * 100),
            filaBarra("Calidad del producto", c.calidad + " / 5", c.calidad / 5 * 100),
            filaBarra("Nos recomendaría", c.recomienda + "%", c.recomienda, "verde"),
            h("h4", { texto: "¿Cuántas estrellas dieron?" }),
            ...[5, 4, 3, 2, 1].map((n) => filaBarra(n + " ★", String(c.distribucion[n - 1]), c.distribucion[n - 1] / maxDist * 100)));
        comentarios.replaceChildren(...(c.comentarios.length ? c.comentarios.map((x) => h("div", { class: "comentario" },
            h("p", {}, h("span", { class: "estrellas", texto: estrellas(x.estrellas) }), h("small", { texto: " Pedido #" + x.idPedido + " · " + UI.fecha(x.fecha.slice(0, 10)) + (x.recomienda ? " · Recomienda" : "") })),
            h("p", { texto: "“" + x.texto + "”" })))
            : [h("p", { class: "vacio", texto: "Los clientes no dejaron comentarios." })]));
    }

    // ---------- Clientes ----------
    function clientes() {
        const c = datos.clientes;
        const total = c.atendidos;
        el("clientes-resumen").replaceChildren(
            h("div", { class: "mini-kpis" }, miniKpi(total, "clientes"), miniKpi(c.nuevos, "nuevos"), miniKpi(c.recurrentes, "recurrentes")),
            total ? h("div", { class: "barra-doble", title: "Nuevos vs. recurrentes" },
                h("i", { class: "nuevo", style: "width:" + (c.nuevos / total * 100) + "%" }),
                h("i", { class: "recurrente", style: "width:" + (c.recurrentes / total * 100) + "%" })) : null,
            h("p", { class: "dato", texto: "Nuevo: su primer pedido fue en este periodo. Recurrente: ya había comprado antes. No incluye ventas de caja." }));
        el("clientes-top").replaceChildren(c.top.length ? tabla(["Cliente", "Pedidos", "Total", "Tipo"], c.top.map((x) =>
            [x.nombre, x.pedidos, UI.soles(x.total), x.nuevo ? "Nuevo" : "Recurrente"])) : h("p", { class: "vacio", texto: "Sin clientes en el periodo." }));
    }

    return { cargar };
})();
