/* ===== Almacén: ingreso directo de productos terminados que traen los proveedores (ej. gaseosas) =====
   A diferencia de las solicitudes de productos base (que quedan "En camino"), aquí el stock del producto
   del catálogo sube en el momento de registrar el ingreso. */
(async function () {
    await UI.listo;
    const contenedor = document.getElementById("tabla-ingresos");
    let ingresos = [];

    const formulario = UI.modalForm({
        id: "modal-ingreso", titulo: "Registrar ingreso", boton: "Registrar",
        campos: [
            { id: "proveedor", etiqueta: "Proveedor", tipo: "select", requerido: true },
            { id: "producto", etiqueta: "Producto que ingresa", tipo: "select", requerido: true },
            { id: "cantidad", etiqueta: "Cantidad (unidades)", tipo: "number", min: "1", step: "1", requerido: true },
            { id: "costo", etiqueta: "Costo total pagado (S/) — opcional", tipo: "number", min: "0", step: "0.01" }
        ],
        alGuardar: async (valores) => {
            const cantidad = Number(valores.cantidad);
            if (!Number.isInteger(cantidad) || cantidad < 1) {
                throw new Error("La cantidad debe ser un número entero desde 1");
            }
            const costo = valores.costo === "" ? null : Math.round(parseFloat(valores.costo) * 100) / 100;
            if (costo !== null && (isNaN(costo) || costo < 0)) {
                throw new Error("El costo no puede ser negativo");
            }
            const respuesta = await api("/api/ingresos-productos", "POST", {
                idProveedor: parseInt(valores.proveedor, 10), idProducto: parseInt(valores.producto, 10), cantidad: cantidad, costoTotal: costo
            });
            UI.alerta("success", respuesta.mensaje);
            await cargar();
        }
    });

    async function cargar() {
        try {
            ingresos = await api("/api/ingresos-productos");
            dibujar();
        } catch (e) {
            UI.estado(contenedor, e.message);
        }
    }

    function dibujar() {
        const texto = UI.filtro.q.toLowerCase();
        const vistos = ingresos.filter((i) => !texto || [i.producto, i.proveedor].join(" ").toLowerCase().includes(texto));
        if (!vistos.length) {
            UI.estado(contenedor, ingresos.length ? "No hay ingresos que coincidan con tu búsqueda." : "Aún no hay ingresos registrados.");
            return;
        }
        contenedor.replaceChildren(UI.tabla(["Fecha", "Proveedor", "Producto", "Cantidad", "Costo total"],
            vistos.map((i) => [UI.fecha(i.fecha.slice(0, 10)) + " " + i.fecha.slice(11), i.proveedor, i.producto,
                h("strong", { texto: "+" + i.cantidad }), i.costoTotal === null ? "—" : UI.soles(i.costoTotal)]),
            vistos.length + " ingresos (los más recientes)"));
    }

    document.getElementById("btn-nuevo").onclick = async () => {
        try {
            const proveedores = await api("/api/proveedores");
            // Solo productos que controlan stock (sin panes) y que no estén eliminados
            const productos = (await api("/api/stock")).filter((p) => p.categoria !== "Producto eliminado");
            if (!proveedores.length || !productos.length) {
                UI.toast(!proveedores.length ? "Primero registra un proveedor" : "No hay productos que controlen stock", false);
                return;
            }
            formulario.ponerOpciones("proveedor", proveedores.map((p) => ({ valor: p.id, texto: p.nombre })));
            formulario.ponerOpciones("producto", productos.map((p) => ({ valor: p.id, texto: p.nombre + " (stock: " + p.stock + ")" })));
            formulario.abrir({ proveedor: proveedores[0].id, producto: productos[0].id });
        } catch (e) {
            UI.toast(e.message, false);
        }
    };

    UI.alFiltrar = dibujar;
    cargar();
})();
