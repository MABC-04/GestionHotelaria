import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Contrato HTTP de la bitácora de auditoría (S4). */

export interface BitacoraFiltros {
  entidad?: string;
  entidadId?: string;
  actor?: string;
  accion?: string;
  desde?: string;
  hasta?: string;
  pagina?: number;
  tamano?: number;
}

export interface BitacoraEntry {
  id: string;
  entidad: string;
  entidadId: string;
  campo: string | null;
  valorAnterior: string | null;
  valorNuevo: string | null;
  accion: string;
  fecha: string;
  usuario: string;
}

export interface PaginaBitacora {
  contenido: BitacoraEntry[];
  pagina: number;
  tamano: number;
  totalElementos: number;
  totalPaginas: number;
  primera: boolean;
  ultima: boolean;
}

@Injectable({ providedIn: 'root' })
export class BitacoraService {
  private readonly http = inject(HttpClient);

  listar(filtros: BitacoraFiltros = {}): Observable<PaginaBitacora> {
    let parametros = new HttpParams();
    if (filtros.entidad) parametros = parametros.set('entidad', filtros.entidad);
    if (filtros.entidadId) parametros = parametros.set('entidadId', filtros.entidadId);
    if (filtros.actor) parametros = parametros.set('actor', filtros.actor);
    if (filtros.accion) parametros = parametros.set('accion', filtros.accion);
    if (filtros.desde) parametros = parametros.set('desde', filtros.desde);
    if (filtros.hasta) parametros = parametros.set('hasta', filtros.hasta);
    if (filtros.pagina !== undefined) parametros = parametros.set('pagina', filtros.pagina);
    if (filtros.tamano !== undefined) parametros = parametros.set('tamano', filtros.tamano);
    return this.http.get<PaginaBitacora>('/api/bitacora', { params: parametros });
  }
}
