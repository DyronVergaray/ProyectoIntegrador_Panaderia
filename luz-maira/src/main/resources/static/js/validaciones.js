/* =====================================================================
   Validaciones compartidas del formulario (se escriben una vez y se usan en todas las pantallas):
    - ClaveSegura: reglas de contraseña segura + medidor con barra de 3 niveles
    - Nombres:     nombres y apellidos solo con letras (con tildes, ñ o ü); no deja escribir emojis ni símbolos
   Las MISMAS reglas las vuelve a comprobar el servidor (ClaveSeguraValidator y Reglas.java):
   esto es solo ayuda visual para el usuario, no una protección por sí sola.
   ===================================================================== */

const ClaveSegura = {
    MINIMO: 8,
    MUY_SEGURA: 12,        // desde este largo, cumpliendo todo lo demás, la contraseña es "Muy segura"

    // Palabras demasiado comunes (se comparan solo las letras, en minúscula y sin tildes)
    COMUNES: ["password", "contrasena", "qwerty", "admin", "administrador", "panaderia", "luzmayra", "abc", "abcd",
        "abcdef", "letmein", "welcome", "iloveyou", "cliente", "despachador", "entregador", "almacenero", "cajero", "usuario"],

    esComun(clave) {
        const letras = clave.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^a-z]/g, "");
        return ClaveSegura.COMUNES.includes(letras);
    },

    // Lista de requisitos: lo que se muestra debajo del campo y lo que se exige
    requisitos(clave) {
        return [
            { texto: "Mínimo " + ClaveSegura.MINIMO + " caracteres", ok: clave.length >= ClaveSegura.MINIMO },
            { texto: "Una letra mayúscula", ok: /\p{Lu}/u.test(clave) },
            { texto: "Una letra minúscula", ok: /\p{Ll}/u.test(clave) },
            { texto: "Un número", ok: /\p{Nd}/u.test(clave) },
            { texto: "Un carácter especial (por ejemplo ! @ # $ % &)", ok: /[^\p{Lu}\p{Ll}\p{Nd}\s]/u.test(clave) },
            { texto: "Que no sea una contraseña común (password, admin…)", ok: clave === "" || !ClaveSegura.esComun(clave) }
        ];
    },

    // 0 = Inseguro (rojo), 1 = Seguro (amarillo), 2 = Muy seguro (verde)
    nivel(clave) {
        if (!ClaveSegura.requisitos(clave).every((r) => r.ok)) {
            return 0;
        }
        return clave.length >= ClaveSegura.MUY_SEGURA ? 2 : 1;
    },

    NOMBRES_NIVEL: ["Inseguro", "Seguro", "Muy seguro"],

    // Devuelve el texto del error, o "" si la contraseña se puede guardar (nivel Seguro o Muy seguro)
    error(clave) {
        if (clave === "") {
            return "Ingresa una contraseña";
        }
        if (ClaveSegura.nivel(clave) === 0) {
            return "La contraseña no es segura: necesita mínimo 8 caracteres, mayúscula, minúscula, número y un carácter especial";
        }
        return "";
    },

    // Crea el medidor y lo conecta al campo de contraseña. Uso: campo.after(ClaveSegura.medidor(campo));
    // Comportamiento:
    //  - Oculto mientras el campo no se haya tocado.
    //  - Con el campo seleccionado: barra de 3 niveles + lista de requisitos.
    //  - Al salir del campo: se esconde la lista y quedan solo la barra y un mensaje corto
    //    ("Contraseña débil", "segura" o "muy segura"). Si el campo quedó vacío, se oculta todo.
    medidor(campo) {
        const relleno = h("div", { class: "medidor-relleno" });
        const nivel = h("p", { class: "medidor-nivel", "aria-live": "polite" });
        const lista = h("ul", { class: "medidor-lista" });
        const caja = h("div", { class: "medidor", "data-nivel": "vacio", hidden: true },
            h("div", { class: "medidor-barra" }, relleno), nivel, lista);
        let enfocado = false;
        let espera = null;

        const actualizar = () => {
            const clave = campo.value;
            const n = clave === "" ? "vacio" : String(ClaveSegura.nivel(clave));
            caja.dataset.nivel = n;
            caja.dataset.foco = enfocado ? "si" : "no";
            lista.replaceChildren(...ClaveSegura.requisitos(clave).map((r) =>
                h("li", { class: r.ok ? "ok" : "", texto: (r.ok ? "✓ " : "✗ ") + r.texto })));
            if (enfocado) {
                nivel.innerText = clave === "" ? "Escribe tu contraseña" : "Seguridad: " + ClaveSegura.NOMBRES_NIVEL[Number(n)];
            } else {
                nivel.innerText = n === "0" ? "Contraseña débil: no cumple los requisitos"
                    : n === "1" ? "Contraseña segura" : "Contraseña muy segura";
            }
            // Visible si el campo está seleccionado o tiene texto. Al quedar vacío y sin foco se oculta con una
            // pequeña demora para que el clic en "Crear cuenta" no se pierda si el formulario cambia de alto.
            clearTimeout(espera);
            if (enfocado || clave !== "") {
                caja.hidden = false;
            } else {
                espera = setTimeout(() => { caja.hidden = !enfocado && campo.value === ""; }, 250);
            }
        };
        campo.addEventListener("input", actualizar);
        campo.addEventListener("focus", () => { enfocado = true; actualizar(); });
        campo.addEventListener("blur", () => { enfocado = false; actualizar(); });
        actualizar();
        return caja;
    }
};

const Nombres = {
    LETRAS: "A-Za-zÁÉÍÓÚÜÑáéíóúüñ",
    PERMITIDO: /^[A-Za-zÁÉÍÓÚÜÑáéíóúüñ]+( [A-Za-zÁÉÍÓÚÜÑáéíóúüñ]+)*$/,
    MENSAJE: "solo admite letras (con tildes, ñ o ü), sin números, emojis ni símbolos",

    // Quita lo que no sea letra o espacio y deja un solo espacio entre palabras
    limpiar(texto) {
        return texto.replace(/[^A-Za-zÁÉÍÓÚÜÑáéíóúüñ ]/gu, "").replace(/ {2,}/g, " ").replace(/^ /, "");
    },

    // Mientras la persona escribe (o pega), borra al instante los caracteres no permitidos
    restringir(campo) {
        campo.addEventListener("input", () => {
            const limpio = Nombres.limpiar(campo.value);
            if (limpio !== campo.value) {
                const quitados = campo.value.length - limpio.length;
                const posicion = Math.max(0, (campo.selectionStart || 0) - quitados);
                campo.value = limpio;
                campo.setSelectionRange(posicion, posicion);
            }
        });
    },

    // Texto del error, o "" si está bien. Un campo vacío lo controla el "requerido" de cada formulario.
    error(texto, etiqueta) {
        if (texto !== "" && !Nombres.PERMITIDO.test(texto)) {
            return etiqueta + " " + Nombres.MENSAJE;
        }
        return "";
    }
};
