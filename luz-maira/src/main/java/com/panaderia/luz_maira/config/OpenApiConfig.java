package com.panaderia.luz_maira.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.tags.Tag;

/**
 * Documentación de la API con Swagger (springdoc-openapi). Pantalla: /swagger-ui.html (solo Administrador, ver SecurityConfig).
 *
 * Patrón: la descripción de cada endpoint vive AQUÍ, en una sola tabla (método + ruta -> grupo, resumen y descripción),
 * y un OpenApiCustomizer la aplica a lo que Spring detectó en los controladores. Así los controladores no se llenan de
 * anotaciones. Al crear un endpoint nuevo, agrega su línea en la tabla; si falta, al arrancar el log avisa cuál es.
 */
@Configuration
public class OpenApiConfig {

    private static final Logger log = LoggerFactory.getLogger(OpenApiConfig.class);

    /** Descripción de un endpoint. */
    private record Doc(String grupo, String resumen, String descripcion) { }

    // Grupos en el orden en que se muestran en Swagger
    private static final String SESION = "1. Sesión y cuenta";
    private static final String CATALOGO = "2. Catálogo y productos";
    private static final String PEDIDOS = "3. Pedidos";
    private static final String CAJA = "4. Caja";
    private static final String ENTREGAS = "5. Despacho y entregas";
    private static final String INVENTARIO = "6. Inventario y proveedores";
    private static final String FLOTA = "7. Entregadores y vehículos";
    private static final String USUARIOS = "8. Usuarios";
    private static final String DASHBOARD = "9. Dashboard";

    private static final Map<String, Doc> DOCS = new LinkedHashMap<>();

    private static void doc(String metodo, String ruta, String grupo, String resumen, String descripcion) {
        DOCS.put(metodo + " " + ruta, new Doc(grupo, resumen, descripcion));
    }

    static {
        // ---------- Sesión y cuenta ----------
        doc("POST", "/api/login", SESION, "Iniciar sesión",
                "Recibe correo y contraseña. Si son correctos abre la sesión (cookie JSESSIONID). Si la cuenta tiene verificación en 2 pasos, "
                + "responde { requiere2fa: true } y la sesión NO se abre hasta enviar el código en /api/login/2fa. "
                + "Después de 5 fallos seguidos el correo se bloquea unos minutos. Acceso: público.");
        doc("POST", "/api/login/2fa", SESION, "Iniciar sesión: código de 2 pasos",
                "Segundo paso del login: recibe el código de 6 dígitos de la app autenticadora. Máximo 5 fallos y el correo se bloquea. Acceso: público.");
        doc("POST", "/api/logout", SESION, "Cerrar sesión", "Cierra la sesión actual y borra la cookie. Acceso: público.");
        doc("GET", "/api/me", SESION, "Datos del usuario en sesión",
                "Devuelve nombre, correo y rol del usuario que inició sesión. El menú y las pantallas se arman con esto. Acceso: cualquier usuario con sesión.");
        doc("POST", "/api/registro", SESION, "Crear cuenta de cliente",
                "Registra una cuenta nueva con rol Cliente (nombres, teléfono, correo y contraseña). Acceso: público.");
        doc("POST", "/api/me/clave", SESION, "Cambiar mi contraseña",
                "Cambia la contraseña de quien tiene la sesión abierta. Pide la contraseña actual y limita los intentos fallidos. Acceso: cualquier usuario con sesión.");
        doc("GET", "/api/2fa/estado", SESION, "Verificación en 2 pasos: estado",
                "Indica si el usuario ya activó la verificación en 2 pasos { activo }. Acceso: cualquier usuario con sesión.");
        doc("POST", "/api/2fa/preparar", SESION, "Verificación en 2 pasos: generar clave",
                "Genera una clave nueva para escanear con la app autenticadora ({ clave, uri }). Queda solo en la sesión; todavía no se guarda. Acceso: cualquier usuario con sesión.");
        doc("POST", "/api/2fa/activar", SESION, "Verificación en 2 pasos: activar",
                "Comprueba el primer código de 6 dígitos y recién entonces guarda la clave. Acceso: cualquier usuario con sesión.");
        doc("POST", "/api/2fa/desactivar", SESION, "Verificación en 2 pasos: desactivar",
                "Desactiva la verificación en 2 pasos; exige un código vigente. Acceso: cualquier usuario con sesión.");

        // ---------- Catálogo y productos ----------
        doc("GET", "/api/categorias", CATALOGO, "Listar categorías",
                "Categorías de productos (Panes, Pasteles, Bocaditos...). La categoría 'Producto eliminado' solo la ven Administrador y Almacenero. Acceso: público.");
        doc("GET", "/api/productos", CATALOGO, "Catálogo de productos",
                "Productos con nombre, descripción, precio, imagen y stock. Los agotados solo los ven Administrador y Almacenero, que también pueden filtrar "
                + "con pocoStock (stock <= mínimo) y desabastecidos (stock = 0). Acceso: público.");
        doc("GET", "/api/productos/favoritos", CATALOGO, "Productos favoritos",
                "Los productos más pedidos, para la portada de la tienda. Acceso: público.");
        doc("GET", "/api/promociones", CATALOGO, "Promociones vigentes",
                "Promociones activas (por ejemplo, cupcakes de regalo por cada S/ 100 de compra). Se muestran en la portada y se aplican al confirmar el pedido. Acceso: público.");
        doc("GET", "/api/stock", CATALOGO, "Stock de productos",
                "Productos que controlan stock (todos menos los panes), con los mismos filtros pocoStock y desabastecidos. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/productos", CATALOGO, "Crear producto",
                "Da de alta un producto con categoría, precio, descripción y stock. Acceso: Administrador y Almacenero.");
        doc("PUT", "/api/productos/{id}", CATALOGO, "Editar producto",
                "Modifica los datos de un producto (nombre, descripción, precio, categoría, stock). Acceso: Administrador y Almacenero.");
        doc("DELETE", "/api/productos/{id}", CATALOGO, "Eliminar producto (baja lógica)",
                "No borra el producto: lo pasa a la categoría 'Producto eliminado' para conservar el historial de pedidos. Acceso: Administrador y Almacenero.");
        doc("POST", "/api/productos/{id}/imagen", CATALOGO, "Subir foto del producto",
                "Sube o reemplaza la foto (JPG, PNG o WEBP de hasta 2 MB). Acceso: Administrador y Almacenero.");

        // ---------- Pedidos ----------
        doc("GET", "/api/tipos-pedido", PEDIDOS, "Tipos de pedido disponibles",
                "Formas de recibir el pedido que puede elegir el cliente (Virtual: recojo en tienda, Delivery). Presencial y Personalizado no aparecen: "
                + "uno es de la cajera y el otro tiene su propio formulario. Acceso: Cliente y Cajero.");
        doc("POST", "/api/pedidos", PEDIDOS, "Confirmar un pedido",
                "Consolida el carrito: el servidor toma precios y stock de la base de datos, descuenta stock, aplica promociones si el cliente lo pidió "
                + "y genera el código de 3 dígitos para retirar el pedido. Lo usa el cliente (pedido virtual o delivery) y la cajera (venta presencial). Acceso: Cliente y Cajero.");
        doc("GET", "/api/pedidos/mios", PEDIDOS, "Mi historial de pedidos",
                "Pedidos del cliente que inició sesión, del más reciente al más antiguo. Acceso: Cliente.");
        doc("GET", "/api/pedidos", PEDIDOS, "Historial completo de pedidos",
                "Todos los pedidos con filtros opcionales: q (N.º, código, cliente o correo), tipo, estado, desde/hasta (AAAA-MM-DD), orden y dir. Acceso: Administrador.");
        doc("GET", "/api/pedidos/{id}", PEDIDOS, "Detalle de un pedido",
                "Datos del cliente, productos, promociones aplicadas y, si es personalizado, las características pedidas (MongoDB). "
                + "El cliente solo ve los suyos; la cajera solo los presenciales; Despachador, Entregador y Almacenero no ven el código de retiro. Acceso: cualquier rol con sesión.");

        // ---------- Caja ----------
        doc("GET", "/api/caja/ventas", CAJA, "Historial de ventas presenciales",
                "Ventas registradas en caja, con filtro opcional por fecha y hora: desde y hasta con formato yyyy-MM-ddTHH:mm. Acceso: Cajero.");
        doc("GET", "/api/caja/reporte", CAJA, "Reporte de fin de turno",
                "Cantidad de ventas, unidades vendidas, ingreso total y detalle por producto del periodo. Con soloMias=true (por defecto) cuenta solo "
                + "las ventas de la cajera que lo pide. Las canceladas no se cuentan. Acceso: Cajero.");

        // ---------- Despacho y entregas ----------
        doc("GET", "/api/despacho", ENTREGAS, "Pedidos por despachar",
                "Pedidos Virtuales pendientes de entregar en tienda. Acceso: Despachador.");
        doc("POST", "/api/despacho/{id}/confirmar", ENTREGAS, "Confirmar despacho en tienda",
                "Marca el pedido como entregado si el código de 3 dígitos que muestra el cliente coincide. Acceso: Despachador.");
        doc("GET", "/api/asignaciones", ENTREGAS, "Pedidos por asignar",
                "Pedidos Delivery y Personalizados que aún no tienen conductor ni vehículo. Acceso: Almacenero y Administrador.");
        doc("GET", "/api/asignaciones/recursos", ENTREGAS, "Conductores y vehículos disponibles",
                "Conductores y vehículos en estado 'Disponible' que se pueden asignar. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/asignaciones", ENTREGAS, "Asignar conductor y vehículo",
                "Asigna un conductor y un vehículo disponibles a un pedido; ambos pasan a no disponibles hasta que se entregue. Acceso: Almacenero y Administrador.");
        doc("GET", "/api/entregas", ENTREGAS, "Mis entregas",
                "Pedidos Delivery y Personalizados asignados al entregador que tiene la sesión. Acceso: Entregador.");
        doc("POST", "/api/entregas/{id}/confirmar", ENTREGAS, "Confirmar entrega al cliente",
                "Marca como entregado un pedido asignado a este entregador, con el código de 3 dígitos del cliente. Libera conductor y vehículo. Acceso: Entregador.");

        // ---------- Inventario y proveedores ----------
        doc("GET", "/api/materias", INVENTARIO, "Listar materias primas",
                "Productos base (harina, huevos, levadura...) con stock, stock mínimo, unidad de medida y foto. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/materias", INVENTARIO, "Crear materia prima", "Da de alta una materia prima con su unidad y stock mínimo. Acceso: Almacenero y Administrador.");
        doc("PUT", "/api/materias/{id}", INVENTARIO, "Editar materia prima", "Modifica nombre, unidad, stock o stock mínimo. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/materias/{id}/imagen", INVENTARIO, "Subir foto de la materia prima",
                "Sube o reemplaza la foto (JPG, PNG o WEBP de hasta 2 MB). Acceso: Almacenero y Administrador.");
        doc("GET", "/api/proveedores", INVENTARIO, "Listar proveedores", "Proveedores con RUC, descripción y foto. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/proveedores", INVENTARIO, "Crear proveedor", "Da de alta un proveedor. Acceso: Almacenero y Administrador.");
        doc("PUT", "/api/proveedores/{id}", INVENTARIO, "Editar proveedor", "Modifica los datos de un proveedor. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/proveedores/{id}/imagen", INVENTARIO, "Subir foto del proveedor",
                "Sube o reemplaza la foto (JPG, PNG o WEBP de hasta 2 MB). Acceso: Almacenero y Administrador.");
        doc("GET", "/api/movimientos", INVENTARIO, "Registro diario de consumo",
                "Consumo diario de materias primas en producción. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/movimientos", INVENTARIO, "Registrar consumo del día",
                "Anota qué materias primas se usaron hoy y descuenta su stock. Acceso: Almacenero y Administrador.");
        doc("GET", "/api/ingresos-productos", INVENTARIO, "Ingresos de productos terminados",
                "Historial de productos terminados comprados a proveedores. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/ingresos-productos", INVENTARIO, "Registrar ingreso de productos terminados",
                "Ingreso directo de productos de un proveedor: suma al stock del catálogo al instante. Acceso: Almacenero y Administrador.");
        doc("GET", "/api/solicitudes", INVENTARIO, "Solicitudes de compra a proveedores",
                "Pedidos de materias primas a proveedores, con su estado (En camino o Recibido). Acceso: Almacenero y Administrador.");
        doc("POST", "/api/solicitudes", INVENTARIO, "Crear solicitud de compra",
                "Pide una materia prima a un proveedor con cantidad, precio y fecha estimada de entrega. Queda 'En camino'. Acceso: Almacenero y Administrador.");
        doc("POST", "/api/solicitudes/{id}/recibir", INVENTARIO, "Recibir una solicitud",
                "Marca la solicitud como Recibida y suma la cantidad al stock de la materia prima. Acceso: Almacenero y Administrador.");

        // ---------- Entregadores y vehículos ----------
        doc("GET", "/api/entregadores", FLOTA, "Listar entregadores", "Conductores con su disponibilidad y si ya tienen acceso al sistema. Acceso: Administrador.");
        doc("POST", "/api/entregadores", FLOTA, "Crear entregador con su cuenta",
                "Registra al entregador junto con su correo y contraseña. El rol Entregador lo fija el servidor. Acceso: Administrador.");
        doc("PUT", "/api/entregadores/{id}", FLOTA, "Editar entregador", "Modifica nombre, teléfono y disponibilidad. Acceso: Administrador.");
        doc("POST", "/api/entregadores/{id}/acceso", FLOTA, "Crear acceso a un entregador",
                "Crea correo y contraseña para un entregador que aún no tenía cuenta. Acceso: Administrador.");
        doc("PUT", "/api/entregadores/{id}/clave", FLOTA, "Cambiar contraseña de un entregador", "Restablece su contraseña. Acceso: Administrador.");
        doc("GET", "/api/vehiculos", FLOTA, "Listar vehículos", "Vehículos de reparto con placa, marca, capacidad y estado. Acceso: Administrador.");
        doc("POST", "/api/vehiculos", FLOTA, "Crear vehículo", "Da de alta un vehículo de reparto. Acceso: Administrador.");
        doc("PUT", "/api/vehiculos/{id}", FLOTA, "Editar vehículo", "Modifica los datos o el estado de un vehículo. Acceso: Administrador.");

        // ---------- Usuarios ----------
        doc("GET", "/api/roles", USUARIOS, "Listar roles", "Roles del sistema: Cliente, Cajero, Almacenero, Administrador, Despachador y Entregador. Acceso: Administrador.");
        doc("GET", "/api/usuarios", USUARIOS, "Listar usuarios", "Todas las cuentas con su rol. Acceso: Administrador.");
        doc("POST", "/api/usuarios", USUARIOS, "Crear usuario con rol", "Crea una cuenta con el rol elegido. Acceso: Administrador.");
        doc("DELETE", "/api/usuarios/{id}/rol", USUARIOS, "Retirar el rol a un usuario",
                "Devuelve la cuenta a Cliente (no la borra). El usuario pierde el acceso de su rol al instante. Un administrador no puede quitarse el rol a sí mismo. Acceso: Administrador.");

        // ---------- Dashboard ----------
        doc("GET", "/api/dashboard", DASHBOARD, "Resumen del negocio",
                "Ventas, pedidos, clientes, productos y materias primas del periodo. Parámetros: rango (7, 30, mes o personalizado con desde/hasta), "
                + "y los filtros de dias, productos y estados marcados en los gráficos. Acceso: Administrador.");
        doc("GET", "/api/dashboard/analisis", DASHBOARD, "Reportes de análisis",
                "Ventas por categoría y día, horas pico, entregas, stock en riesgo, gasto en proveedores, clientes y, desde MongoDB, calificaciones "
                + "y pedidos personalizados. Acceso: Administrador.");
        doc("GET", "/api/dashboard/excel", DASHBOARD, "Exportar el dashboard a Excel",
                "Descarga un .xlsx con todos los datos del dashboard (SQL Server y MongoDB) y los mismos filtros. Acceso: Administrador.");
    }

    @Bean
    OpenAPI informacionDeLaApi() {
        return new OpenAPI().info(new Info()
                .title("Panadería Luz Mayra - API")
                .version("1.0")
                .description("Servicios del sistema web de pedidos. La API usa sesión (cookie JSESSIONID): inicia sesión con POST /api/login "
                        + "desde esta misma pantalla y luego prueba los demás endpoints. Cada descripción indica qué rol puede usarlo."));
    }

    /** Aplica la tabla DOCS a los endpoints que Spring encontró y avisa por log los que no tienen descripción. */
    @Bean
    OpenApiCustomizer descripciones() {
        return openApi -> {
            List<String> sinDescripcion = new ArrayList<>();
            if (openApi.getPaths() != null) {
                openApi.getPaths().forEach((ruta, item) -> item.readOperationsMap().forEach((metodo, operacion) -> {
                    Doc doc = DOCS.get(metodo.name() + " " + ruta);
                    if (doc == null) {
                        sinDescripcion.add(metodo.name() + " " + ruta);
                        return;
                    }
                    operacion.setSummary(doc.resumen());
                    operacion.setDescription(doc.descripcion());
                    operacion.setTags(List.of(doc.grupo()));
                }));
            }
            // Los grupos salen ordenados por su número
            List<String> grupos = DOCS.values().stream().map(Doc::grupo).distinct().sorted().toList();
            openApi.setTags(grupos.stream().map(g -> new Tag().name(g)).toList());
            if (!sinDescripcion.isEmpty()) {
                log.warn("Swagger: endpoints sin descripción en OpenApiConfig: {}", sinDescripcion);
            }
        };
    }
}
