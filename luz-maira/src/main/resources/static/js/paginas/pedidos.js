/* ===== Historial del cliente, ventas presenciales de la cajera y pedidos personalizados del admin (misma tabla y mismo detalle) =====
   - Cliente: solo sus pedidos.
   - Cajera: solo las ventas Presencial, con filtro por fecha y hora (el servidor aplica el filtro).
   - Admin: pedidos Personalizados. */
(async function () {
    await UI.listo;
    const modo = document.body.dataset.modo;            // "historial" o "admin"
    const esCliente = UI.usuario.rol === "Cliente";     // el cliente ve solo lo suyo
    const esCajera = UI.usuario.rol === "Cajero";       // la cajera ve solo ventas presenciales
    const contenedor = document.getElementById("tabla-pedidos");
    const detalle = UI.modal({ id: "modal-detalle", titulo: "Detalle del Pedido", contenido: [] });
    let pedidos = [];
    let desde = null, hasta = null;                     // campos de fecha y hora (solo la cajera)

    if (esCajera) {
        document.querySelector(".titulo-app").textContent = "Historial de Ventas Presenciales";
        contenedor.before(filtroFechas());
    }

    // Filtro de la cajera: "Desde" y "Hasta" con fecha y hora; cualquiera puede quedar vacío
    function filtroFechas() {
        desde = h("input", { type: "datetime-local", "aria-label": "Desde (fecha y hora)" });
        hasta = h("input", { type: "datetime-local", "aria-label": "Hasta (fecha y hora)" });
        const aplicar = () => {
            if (desde.value && hasta.value && desde.value > hasta.value) {
                UI.toast("El inicio no puede ser posterior al final", false);
                return;
            }
            cargar();
        };
        const limpiar = () => { desde.value = ""; hasta.value = ""; cargar(); };
        return h("div", { class: "filtros-historial" },
            h("label", { class: "campo" }, h("span", { texto: "Desde" }), desde),
            h("label", { class: "campo" }, h("span", { texto: "Hasta" }), hasta),
            h("button", { class: "btn", onclick: aplicar }, "Filtrar"),
            h("button", { class: "btn btn-borde", onclick: limpiar }, "Quitar filtro"));
    }

    function rutaPedidos() {
        if (esCajera) {
            const datos = new URLSearchParams();
            if (desde.value) { datos.set("desde", desde.value); }
            if (hasta.value) { datos.set("hasta", hasta.value); }
            return "/api/pedidos/presenciales" + (datos.toString() ? "?" + datos : "");
        }
        return modo === "admin" ? "/api/pedidos?tipo=Personalizado" : (esCliente ? "/api/pedidos/mios" : "/api/pedidos");
    }

    async function cargar() {
        try {
            pedidos = await api(rutaPedidos());
            const pendientes = pedidos.filter((p) => p.estado === "Pendiente").length;
            const entregados = pedidos.filter((p) => p.estado === "Entregado").length;
            const total = pedidos.reduce((suma, p) => suma + Number(p.total), 0);
            UI.actualizarResumen(esCajera
                ? [pedidos.length + " ventas", "Total vendido: " + UI.soles(total)]
                : esCliente
                    ? [pendientes + " solicitudes pendientes", entregados + " solicitudes recibidas"]
                    : [pendientes + " pedidos por recibir", entregados + " pedidos entregados"]);
            dibujar();
        } catch (e) {
            UI.estado(contenedor, e.message);
        }
    }

    function dibujar() {
        const texto = UI.filtro.q.toLowerCase();
        const vistos = pedidos.filter((p) => !texto || [p.id, p.cliente, p.tipo, p.estado].join(" ").toLowerCase().includes(texto));
        if (!vistos.length) {
            UI.estado(contenedor, "No hay pedidos para mostrar.");
            return;
        }
        const info = (p) => UI.botonInfo(() => verDetalle(p.id));
        let cabeceras, filas;
        if (esCajera) {
            cabeceras = ["ID", "Cliente", "Fecha", "Hora", ">Total", "Estado", "Info"];
            filas = vistos.map((p) => [String(p.id), p.cliente, UI.fecha(p.fechaSolicitud), p.hora, UI.soles(p.total), UI.chip(p.estado), info(p)]);
        } else if (esCliente) {
            cabeceras = ["ID", "Tipo", "Fecha de solicitud", "Fecha estimada de recepción", "Estado", "Info"];
            filas = vistos.map((p) => [String(p.id), p.tipo, UI.fecha(p.fechaSolicitud), UI.fecha(p.fechaEstimada), UI.chip(p.estado), info(p)]);
        } else {
            cabeceras = ["ID", "Cliente", "Tipo", "Fecha de solicitud", "Fecha estimada de recepción", "Estado", "Info"];
            filas = vistos.map((p) => [String(p.id), p.cliente, p.tipo, UI.fecha(p.fechaSolicitud), UI.fecha(p.fechaEstimada), UI.chip(p.estado), info(p)]);
        }
        contenedor.replaceChildren(UI.tabla(cabeceras, filas, vistos.length + (esCliente ? " solicitudes" : esCajera ? " ventas" : " pedidos")));
    }

    function dato(etiqueta, valor) {
        return h("p", {}, h("span", { texto: etiqueta }), valor);
    }

    async function verDetalle(id) {
        try {
            const d = await api("/api/pedidos/" + id);
            detalle.ponerTitulo("Detalle del Pedido #" + d.id);
            detalle.poner([
                h("div", { class: "datos-detalle" },
                    h("div", {}, h("span", { class: "etiqueta", texto: "DATOS DEL CLIENTE" }),
                        dato("Nombre:", d.cliente), dato("Teléfono:", d.telefono || "—"), dato("Email:", d.email),
                        d.direccion ? dato("Dirección:", d.direccion) : null,
                        dato("Tipo de Pedido:", h("span", { class: "chip chip-sencillo", texto: d.tipo }))),
                    h("div", { class: "caja-codigo" }, h("small", { texto: "CÓDIGO DE RETIRO" }),
                        h("strong", { texto: d.codigo || "—" }), h("em", { texto: "Presentar código en caja al retirar" }))),
                h("span", { class: "etiqueta", texto: "PRODUCTOS DEL PEDIDO" }),
                UI.tabla(["Producto", ">Cant.", ">Precio Unit.", ">Subtotal"],
                    d.items.map((i) => [i.producto, "× " + i.cantidad, UI.soles(i.precio), UI.soles(i.subtotal)])),
                h("div", { class: "totales" }, h("p", {}, "Total: ", h("span", { class: "grande", texto: UI.soles(d.total) }))),
                h("div", { class: "modal-pie" }, h("span", { texto: "Fecha de solicitud: " + UI.fecha(d.fechaSolicitud) }),
                    h("span", {}, "Estado: ", UI.chip(d.estado)))
            ]);
            detalle.abrir();
        } catch (e) {
            UI.toast(e.message, false);
        }
    }

    UI.alFiltrar = dibujar;
    cargar();
})();
