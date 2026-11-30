import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type DiasCalendario = 7 | 14 | 30;
export type EstadoCalendario = 'PENDIENTE' | 'CONFIRMADA' | 'EN_CASA';

export interface OcupacionCalendario {
  reservaId: string;
  codigoConfirmacion: string;
  estado: string;
  entrada: string;
  salida: string;
}

export interface RetencionCalendario {
  id: string;
  entrada: string;
  salida: string;
  expiraEn: string;
}

export interface HabitacionCalendario {
  id: string;
  numero: string;
  piso: number;
  tipo: string;
  ocupaciones: OcupacionCalendario[];
  retenciones: RetencionCalendario[];
}

export interface Calendario {
  desde: string;
  hasta: string;
  fechaOperativa: string;
  zonaHoraria: string;
  habitaciones: HabitacionCalendario[];
}

export interface FiltrosCalendario {
  desde?: string;
  dias: DiasCalendario;
  tipo?: string;
  piso?: number;
  habitacion?: string;
  estado?: EstadoCalendario;
}

@Injectable({ providedIn: 'root' })
export class CalendarioService {
  private readonly http = inject(HttpClient);

  consultar(filtros: FiltrosCalendario): Observable<Calendario> {
    let parametros = new HttpParams().set('dias', filtros.dias);
    if (filtros.desde) parametros = parametros.set('desde', filtros.desde);
    if (filtros.tipo) parametros = parametros.set('tipo', filtros.tipo);
    if (filtros.piso !== undefined) parametros = parametros.set('piso', filtros.piso);
    if (filtros.habitacion) parametros = parametros.set('habitacion', filtros.habitacion);
    if (filtros.estado) parametros = parametros.set('estado', filtros.estado);
    return this.http.get<Calendario>('/api/calendario', { params: parametros });
  }
}
