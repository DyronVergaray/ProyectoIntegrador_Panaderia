/* ===== Admin: crear usuarios con rol, ver los registrados y retirar el rol de una cuenta ===== */
(async function () {
    await UI.listo;
    const tarjetas = document.getElementById("tarjetas-rol");
    const tabla = document.getElementById("tabla-usuarios");
    let rolActual = null;

    const formulario = UI.modalForm({
        id: "modal-usuario", titulo: "Nuevo usuario", boton: "Crear usuario",
        campos: [
            { id: "primerNombre", etiqueta: "Primer nombre", requerido: true, maxlength: 20, soloLetras: true },
            { id: "primerApellido", etiqueta: "Primer apellido", requerido: true, maxlength: 20, soloLetras: true },
            { id: "segundoApellido", etiqueta: "Segundo apellido (opcional)", maxlength: 20, soloLetras: true },
            { id: "telefono", etiqueta: "Teléfono (9 dígitos)", tipo: "tel", requerido: true, maxlength: 9 },
            { id: "email", etiqueta: "Correo electrónico", tipo: "email", requerido: true, maxlength: 100 },
            { id: "password", etiqueta: "Contraseña", tipo: "password", requerido: true, maxlength: 50, medidor: true }
        ],
        alGuardar: async (datos) => {
            const errorNombre = Nombres.error(datos.primerNombre, "El primer nombre") || Nombres.error(datos.primerApellido, "El primer apellido")
                || Nombres.error(datos.segundoApellido, "El segundo apellido");
            if (errorNombre !== "") {
                throw new Error(errorNombre);
            }
            if (!/^\d{9}$/.test(datos.telefono)) {
                throw new Error("El teléfono debe tener exactamente 9 dígitos");
            }
            const errorClave = ClaveSegura.error(datos.password);
            if (errorClave !== "") {
                throw new Error(errorClave);
            }
            const respuesta = await api("/api/usuarios", "POST", { ...datos, idRol: rolActual.id });
            UI.toast(respuesta.mensaje + " (" + rolActual.nombre + ")", true);
            await cargarUsuarios();
        }
    });

    async function cargarRoles() {
        try {
            const roles = await api("/api/roles");
            tarjetas.replaceChildren(...roles.filter((r) => r.nombre !== "Cliente").map((r) => h("article", { class: "tarjeta-rol" },
                h("div", { 
                    class: "foto", 
                    style: "background-image: url('/img/" + r.nombre + ".png'); background-size: cover; background-position: center;", 
                    role: "img", 
                    "aria-label": "Imagen del rol " + r.nombre 
                }),
                h("div", { class: "tarjeta-cuerpo" }, h("h3", { texto: r.nombre }), h("p", { texto: DESCRIPCION_ROL[r.nombre] || "" }),
                    h("button", { class: "pastilla-chica", onclick: () => { rolActual = r; formulario.abrir(null, "Nuevo usuario · " + r.nombre); } }, "+ Crear")))));
        } catch (e) {
            UI.estado(tarjetas, e.message);
        }
    }

    // Retirar rol: la cuenta vuelve a ser Cliente (conserva correo, contraseña e historial).
    // No se ofrece en las cuentas Cliente ni en la del propio administrador.
    async function retirarRol(u) {
        const acepta = await UI.confirmar("¿Retirar el rol " + u.rol + "?",
            u.nombreCompleto + " (" + u.email + ") pasará a ser Cliente y perderá los permisos de " + u.rol + ". Si tiene sesión abierta, se cerrará.",
            "Sí, retirar rol");
        if (!acepta) {
            return;
        }
        try {
            const respuesta = await api("/api/usuarios/" + u.id + "/rol", "DELETE");
            UI.toast(respuesta.mensaje, true);
            await cargarUsuarios();
        } catch (e) {
            UI.toast(e.message, false);
        }
    }

    async function cargarUsuarios() {
        try {
            const usuarios = await api("/api/usuarios");
            const accion = (u) => (u.rol === "Cliente" || u.id === UI.usuario.id)
                ? h("span", { class: "sin-accion", texto: u.rol === "Cliente" ? "—" : "Tu cuenta" })
                : h("button", { class: "btn btn-peligro", onclick: () => retirarRol(u) }, "Retirar rol");
            tabla.replaceChildren(UI.tabla(["N.º", "Nombre", "Correo", "Teléfono", "Rol", "Acción"],
                usuarios.map((u) => [String(u.id), u.nombreCompleto, u.email, u.telefono || "", u.rol, accion(u)]), usuarios.length + " usuarios"));
        } catch (e) {
            UI.estado(tabla, e.message);
        }
    }

    cargarRoles();
    cargarUsuarios();
})();
