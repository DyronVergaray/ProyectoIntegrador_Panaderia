/* ===== Mi cuenta: el usuario (de cualquier rol) cambia su propia contraseña =====
   Pide la contraseña actual, la nueva (con la barra de seguridad) y su confirmación.
   Las mismas reglas las vuelve a comprobar el servidor (POST /api/me/clave). */
(async function () {
    await UI.listo;
    if (!UI.usuario) {
        return;
    }
    const caja = document.getElementById("cuenta-caja");
    const icono = (svg) => document.importNode(new DOMParser().parseFromString(svg, "image/svg+xml").documentElement, true);
    const CANDADO = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/></svg>';
    const OJO = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/></svg>';
    const OJO_TACHADO = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 3l18 18"/><path d="M10.6 5.1A10 10 0 0 1 12 5c6.5 0 10 7 10 7a17 17 0 0 1-3.1 4M6.6 6.7C3.7 8.5 2 12 2 12s3.5 7 10 7c1.7 0 3.2-.4 4.5-1"/><path d="M9.9 9.9a3 3 0 0 0 4.2 4.2"/></svg>';

    // Campo de contraseña con botón para mostrar u ocultar lo escrito
    function campoClave(autocompletar) {
        const campo = h("input", { type: "password", maxlength: "50", autocomplete: autocompletar });
        const ojo = h("button", { class: "ver-clave", type: "button", "aria-label": "Mostrar contraseña", title: "Mostrar u ocultar" }, icono(OJO));
        ojo.onclick = () => {
            const visible = campo.type === "password";
            campo.type = visible ? "text" : "password";
            ojo.replaceChildren(icono(visible ? OJO_TACHADO : OJO));
            ojo.setAttribute("aria-label", visible ? "Ocultar contraseña" : "Mostrar contraseña");
        };
        return { campo, envoltura: h("div", { class: "campo-clave" }, campo, ojo) };
    }

    const actual = campoClave("current-password");
    const nueva = campoClave("new-password");
    const repetir = campoClave("new-password");
    const mensaje = h("div", { class: "mensaje", role: "alert" });

    async function guardar(evento) {
        evento.preventDefault();
        mensaje.innerText = "";
        let error = "";
        if (actual.campo.value === "") {
            error = "Ingresa tu contraseña actual";
        } else if (nueva.campo.value === actual.campo.value) {
            error = "La contraseña nueva debe ser distinta de la actual";
        } else if (ClaveSegura.error(nueva.campo.value) !== "") {
            error = ClaveSegura.error(nueva.campo.value);
        } else if (nueva.campo.value !== repetir.campo.value) {
            error = "La confirmación no coincide con la contraseña nueva";
        }
        if (error !== "") {
            mensaje.innerText = error;
            return;
        }
        try {
            const respuesta = await api("/api/me/clave", "POST", { actual: actual.campo.value, nueva: nueva.campo.value });
            UI.alerta("success", respuesta.mensaje);
            for (const c of [actual, nueva, repetir]) {
                c.campo.value = "";
            }
            nueva.campo.dispatchEvent(new Event("input"));   // reinicia la barra de seguridad
        } catch (e) {
            mensaje.innerText = e.message;
        }
    }

    caja.replaceChildren(
        h("div", { class: "avatar" }, icono(CANDADO)),
        h("h1", { texto: "Cambiar contraseña" }),
        h("p", { class: "cuenta-sub", texto: UI.usuario.nombre + " · " + UI.usuario.rol }),
        h("form", { class: "form-cuenta", onsubmit: guardar },
            h("label", { class: "campo" }, h("span", { texto: "Contraseña actual" }), actual.envoltura),
            h("label", { class: "campo" }, h("span", { texto: "Contraseña nueva" }), nueva.envoltura, ClaveSegura.medidor(nueva.campo)),
            h("label", { class: "campo" }, h("span", { texto: "Repite la contraseña nueva" }), repetir.envoltura),
            mensaje,
            h("button", { class: "btn btn-ambar", type: "submit" }, "Guardar contraseña")),
        h("a", { class: "cuenta-volver", href: UI.usuario.panel }, "← Volver a mi panel"));
})();
