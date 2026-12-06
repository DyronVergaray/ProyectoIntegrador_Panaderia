package com.panaderia.luz_maira.dao;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

import com.panaderia.luz_maira.model.Calificacion;
import com.panaderia.luz_maira.model.Personalizado;

/**
 * Lecturas de MongoDB para el reporte de análisis (solo consulta; guardar sigue en CalificacionDAO y PersonalizadoDAO).
 * Las fechas se guardan como texto ISO (2026-11-25T10:30:00), por eso se comparan como texto.
 */
@Repository
public class AnalisisMongoDAO {

    private final MongoTemplate mongo;

    public AnalisisMongoDAO(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    /** Calificaciones con fecha desde (incluida) hasta (excluida), de la más reciente a la más antigua. */
    public List<Calificacion> calificaciones(String desde, String hasta) {
        Query consulta = Query.query(Criteria.where("fecha").gte(desde).lt(hasta)).with(Sort.by(Sort.Direction.DESC, "fecha"));
        return mongo.find(consulta, Calificacion.class);
    }

    /** Solicitudes de pedido personalizado creadas en el periodo. */
    public List<Personalizado> personalizados(String desde, String hasta) {
        return mongo.find(Query.query(Criteria.where("fechaCreacion").gte(desde).lt(hasta)), Personalizado.class);
    }

    /** Solicitudes que todavía esperan respuesta del administrador (de cualquier fecha). */
    public long sinResponder() {
        return mongo.count(Query.query(Criteria.where("estado").is(Personalizado.SOLICITADA)), Personalizado.class);
    }
}
