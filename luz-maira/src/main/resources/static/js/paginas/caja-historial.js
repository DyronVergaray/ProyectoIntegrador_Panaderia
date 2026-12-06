/* ===== Caja: historial de ventas presenciales (con filtro de fecha y hora) y reporte de fin de turno =====
   El servidor filtra y calcula (/api/caja/ventas y /api/caja/reporte); aquí solo se dibuja la tabla, la ventana del
   reporte y sus dos salidas: imprimir y descargar CSV (se abre en Excel). */
(async function () {
    await UI.listo;
    const contenedor = document.getElementById("tabla-pedidos");
    const ventanaReporte = UI.modal({ id: "modal-reporte-caja", titulo: "Reporte de fin de turno", contenido: [] });
    let ventas = [];
    let reporte = null;

    // ---------- Fechas ----------
    const dos = (n) => String(n).padStart(2, "0");
    // Date -> "yyyy-MM-ddTHH:mm" (formato del campo datetime-local), en hora local
    const comoCampo = (d) => d.getFullYear() + "-" + dos(d.getMonth() + 1) + "-" + dos(d.getDate()) + "T" + dos(d.getHours()) + ":" + dos(d.getMinutes());
    const inicioDelDia = (diasAtras) => { const d = new Date(); d.setDate(d.getDate() - diasAtras); d.setHours(0, 0, 0, 0); return d; };
    const finDelDia = (diasAtras) => { const d = inicioDelDia(diasAtras); d.setHours(23, 59, 0, 0); return d; };

    // ---------- Filtros ----------
    const desde = h("input", { type: "datetime-local", "aria-label": "Desde (fecha y hora)" });
    const hasta = h("input", { type: "datetime-local", "aria-label": "Hasta (fecha y hora)" });
    const soloMias = h("input", { type: "checkbox" });
    soloMias.checked = true;                       // por defecto el reporte cuenta solo las ventas de quien lo saca

    // Atajos: llenan el periodo y cargan de inmediato; el activo se marca
    const ATAJOS = [
        ["Hoy", () => [inicioDelDia(0), null]],
        ["Ayer", () => [inicioDelDia(1), finDelDia(1)]],
        ["Últimos 7 días", () => [inicioDelDia(6), null]],
        ["Todo", () => [null, null]]
    ];
    const botonesAtajo = ATAJOS.map(([texto, rango]) => h("button", { type: "button", onclick: () => {
        const [i, f] = rango();
        desde.value = i ? comoCampo(i) : "";
        hasta.value = f ? comoCampo(f) : "";
        cargar();
    } }, texto));

    const cartas = h("div", { class: "caja-resumen" });
    contenedor.before(
        cartas,
        h("div", { class: "caja-paneles" },
            h("section", { class: "caja-panel" },
                h("h2", { texto: "Periodo" }),
                h("div", { class: "caja-campos" },
                    h("label", {}, h("span", { texto: "Desde" }), desde),
                    h("label", {}, h("span", { texto: "Hasta" }), hasta)),
                h("div", { class: "caja-atajos" }, botonesAtajo),
                h("div", { class: "caja-acciones" },
                    h("button", { class: "btn", onclick: () => validarYCargar() }, "Filtrar"),
                    h("button", { class: "enlace-suave", onclick: () => { desde.value = ""; hasta.value = ""; cargar(); } }, "Quitar filtro"))),
            h("section", { class: "caja-panel" },
                h("h2", { texto: "Fin de turno" }),
                h("label", { class: "caja-interruptor" }, soloMias, h("i"), "Solo mis ventas"),
                h("button", { class: "btn btn-ambar btn-reporte", onclick: abrirReporte }, "Ver reporte"),
                h("p", { class: "nota", texto: "Cuenta las ventas del periodo elegido: ingreso total y productos vendidos." }))));

    desde.value = comoCampo(inicioDelDia(0));      // al abrir la página: lo vendido hoy

    function periodoValido() {
        if (desde.value && hasta.value && desde.value > hasta.value) {
            UI.toast("El inicio no puede ser posterior al final", false);
            return false;
        }
        return true;
    }

    function validarYCargar() {
        if (periodoValido()) {
            cargar();
        }
    }

    // desde y hasta viajan como "yyyy-MM-ddTHH:mm", tal como los entrega el campo
    function parametros() {
        const datos = new URLSearchParams();
        if (desde.value) { datos.set("desde", desde.value); }
        if (hasta.value) { datos.set("hasta", hasta.value); }
        return datos;
    }

    function dibujarCartas(vigentes, total) {
        const dato = (titulo, valor, clase) => h("div", { class: "caja-dato " + (clase || "") }, h("small", { texto: titulo }), h("strong", { texto: valor }));
        cartas.replaceChildren(
            dato("Ventas", String(vigentes)),
            dato("Ingreso total", UI.soles(total), "destacado"),
            dato("Ticket promedio", UI.soles(vigentes ? total / vigentes : 0)));
    }

    // ---------- Historial ----------
    async function cargar() {
        try {
            const consulta = parametros().toString();
            ventas = await api("/api/caja/ventas" + (consulta ? "?" + consulta : ""));
            const vigentes = ventas.filter((v) => v.estado !== "Cancelado");
            const total = vigentes.reduce((suma, v) => suma + Number(v.total), 0);
            UI.actualizarResumen([vigentes.length + " ventas", "Total: " + UI.soles(total)]);
            dibujarCartas(vigentes.length, total);
            dibujar();
        } catch (e) {
            UI.estado(contenedor, e.message);
        }
    }

    function dibujar() {
        const texto = UI.filtro.q.toLowerCase();
        const vistas = ventas.filter((v) => !texto || [v.id, v.cajera, v.estado].join(" ").toLowerCase().includes(texto));
        if (!vistas.length) {
            UI.estado(contenedor, "No hay ventas en este periodo. Prueba con otro rango o pulsa «Todo».");
            return;
        }
        const filas = vistas.map((v) => [String(v.id), v.cajera, UI.fecha(v.fecha), v.hora, UI.soles(v.total), UI.chip(v.estado),
            UI.botonInfo(() => UI.verPedido(v.id))]);
        contenedor.replaceChildren(UI.tabla(["ID", "Cajera", "Fecha", "Hora", ">Total", "Estado", "Info"], filas, vistas.length + " ventas"));
    }

    // ---------- Reporte de fin de turno ----------
    async function abrirReporte() {
        if (!periodoValido()) {
            return;
        }
        try {
            const datos = parametros();
            datos.set("soloMias", soloMias.checked);
            reporte = await api("/api/caja/reporte?" + datos);
            ventanaReporte.poner(contenidoReporte());
            ventanaReporte.abrir();
        } catch (e) {
            UI.toast(e.message, false);
        }
    }

    function momento(texto) {
        return texto ? UI.fecha(texto.slice(0, 10)) + " " + texto.slice(11, 16) : "—";
    }

    function periodoTexto() {
        return (reporte.desde || reporte.hasta)
            ? "Del " + (reporte.desde ? momento(reporte.desde) : "inicio") + " al " + (reporte.hasta ? momento(reporte.hasta) : "ahora")
            : "Todo el historial";
    }

    function contenidoReporte() {
        const filas = reporte.productos.map((p) => [p.producto, String(p.unidades), UI.soles(p.ingreso)]);
        filas.push([h("strong", { texto: "TOTAL" }), h("strong", { texto: String(reporte.unidades) }), h("strong", { texto: UI.soles(reporte.ingreso) })]);
        const dato = (titulo, valor, clase) => h("div", { class: clase || "" }, h("small", { texto: titulo }), h("strong", { texto: valor }));
        return [
            h("p", { class: "reporte-meta" }, h("b", { texto: "Cajera: " }), reporte.cajera, " · ", periodoTexto()),
            h("div", { class: "reporte-datos" },
                dato("Ventas", String(reporte.ventas)),
                dato("Unidades", String(reporte.unidades)),
                dato("Ingreso total", UI.soles(reporte.ingreso), "total")),
            reporte.productos.length
                ? h("div", { class: "reporte-lista" }, UI.tabla(["Producto", ">Unidades", ">Ingreso"], filas))
                : h("p", { class: "vacio", texto: "No hay ventas en este periodo." }),
            h("p", { class: "reporte-meta", texto: "Las ventas canceladas no se cuentan. Los productos de regalo suman unidades pero no ingreso." }),
            h("div", { class: "reporte-pie" },
                h("button", { class: "btn btn-borde", onclick: descargarCsv }, "Descargar CSV"),
                h("button", { class: "btn", onclick: imprimir }, "Imprimir"))
        ];
    }

    // Imprimir: se arma una página sencilla en otra pestaña (no depende del CSS del sitio) y se abre el diálogo de impresión
    function imprimir() {
        const escapar = (t) => String(t).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
        const filas = reporte.productos.map((p) =>
            "<tr><td>" + escapar(p.producto) + "</td><td class='n'>" + p.unidades + "</td><td class='n'>" + UI.soles(p.ingreso) + "</td></tr>").join("");
        const pagina = window.open("", "_blank");
        if (!pagina) {
            UI.toast("Permite las ventanas emergentes para imprimir", false);
            return;
        }
        pagina.document.write("<!DOCTYPE html><html lang='es'><head><meta charset='UTF-8'><title>Reporte de fin de turno</title>"
            + "<style>body{font-family:Arial,sans-serif;margin:24px;color:#222}h1{font-size:20px;margin:0 0 4px}p{margin:2px 0}"
            + "table{border-collapse:collapse;width:100%;margin-top:14px}th,td{border:1px solid #999;padding:6px 8px;text-align:left}"
            + ".n{text-align:right}tfoot td{font-weight:bold}.firma{margin-top:48px;display:flex;gap:60px}.firma div{border-top:1px solid #222;padding-top:4px;width:200px;text-align:center}</style></head><body>"
            + "<h1>Panadería Luz Mayra · Reporte de fin de turno</h1>"
            + "<p><b>Cajera:</b> " + escapar(reporte.cajera) + "</p><p><b>Periodo:</b> " + escapar(periodoTexto()) + "</p>"
            + "<p><b>Ventas:</b> " + reporte.ventas + " · <b>Unidades:</b> " + reporte.unidades + " · <b>Ingreso total:</b> " + UI.soles(reporte.ingreso) + "</p>"
            + "<table><thead><tr><th>Producto</th><th class='n'>Unidades</th><th class='n'>Ingreso</th></tr></thead><tbody>" + filas + "</tbody>"
            + "<tfoot><tr><td>TOTAL</td><td class='n'>" + reporte.unidades + "</td><td class='n'>" + UI.soles(reporte.ingreso) + "</td></tr></tfoot></table>"
            + "<div class='firma'><div>Cajera</div><div>Supervisor</div></div></body></html>");
        pagina.document.close();
        pagina.focus();
        pagina.print();
    }

    // CSV con BOM para que Excel respete las tildes; las comillas dentro de un texto se duplican
    function descargarCsv() {
        const celda = (t) => '"' + String(t).replace(/"/g, '""') + '"';
        const lineas = [
            ["Reporte de fin de turno", ""], ["Cajera", reporte.cajera], ["Periodo", periodoTexto()],
            ["Ventas", reporte.ventas], ["Unidades", reporte.unidades], ["Ingreso total", Number(reporte.ingreso).toFixed(2)], [],
            ["Producto", "Unidades", "Ingreso"],
            ...reporte.productos.map((p) => [p.producto, p.unidades, Number(p.ingreso).toFixed(2)]),
            ["TOTAL", reporte.unidades, Number(reporte.ingreso).toFixed(2)]
        ].map((fila) => fila.map(celda).join(","));
        const enlace = h("a", { href: URL.createObjectURL(new Blob(["﻿" + lineas.join("\r\n")], { type: "text/csv;charset=utf-8" })),
            download: "reporte-fin-de-turno-" + comoCampo(new Date()).slice(0, 10) + ".csv" });
        document.body.append(enlace);
        enlace.click();
        enlace.remove();
    }

    UI.alFiltrar = dibujar;
    cargar();
})();
