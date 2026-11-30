import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Contrato HTTP de la bitácora de auditoría (S4). */

export interface BitacoraFiltros {
  entidad?: string;
  entidadId?: string;
  desde?: string;
  hasta?: string;
  limite?: number;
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

@Injectable({ providedIn: 'root' })
export class BitacoraService {
  private readonly http = inject(HttpClient);

  listar(filtros: BitacoraFiltros = {}): Observable<BitacoraEntry[]> {
    let parametros = new HttpParams();
    if (filtros.entidad) parametros = parametros.set('entidad', filtros.entidad);
    if (filtros.entidadId) parametros = parametros.set('entidadId', filtros.entidadId);
    if (filtros.desde) parametros = parametros.set('desde', filtros.desde);
    if (filtros.hasta) parametros = parametros.set('hasta', filtros.hasta);
    if (filtros.limite !== undefined) parametros = parametros.set('limite', filtros.limite);
    return this.http.get<BitacoraEntry[]>('/api/bitacora', { params: parametros });
  }
}
