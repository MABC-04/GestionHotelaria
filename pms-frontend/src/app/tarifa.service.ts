import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface Tarifa {
  id: string;
  codigo: string;
  nombre: string;
  tipoCodigo: string;
  plan: string;
  politicaCodigo: string;
  horasLimite: number | null;
  cargoNoches: number | null;
  cargoPorcentaje: number | null;
  reembolsable: boolean;
  estanciaMinima: number;
  estanciaMaxima: number;
  cierreLlegadaDias: number;
  cierreSalidaDias: number;
  vigenciaInicio: string;
  vigenciaFin: string;
  activa: boolean;
  montoPorNoche: number;
  impuestoPorcentaje: number;
}

export interface GuardarTarifa {
  codigo: string;
  nombre: string;
  tipoCodigo: string;
  politicaCodigo: string;
  plan: string;
  vigenciaInicio: string;
  vigenciaFin: string;
  estanciaMinima: number;
  estanciaMaxima: number;
  cierreLlegadaDias: number;
  cierreSalidaDias: number;
  montoPorNoche: number;
  impuestoPorcentaje: number;
}

@Injectable({ providedIn: 'root' })
export class TarifaService {
  private readonly http = inject(HttpClient);

  listar(): Observable<Tarifa[]> {
    return this.http.get<Tarifa[]>('/api/tarifas');
  }

  obtener(id: string): Observable<Tarifa> {
    return this.http.get<Tarifa>(`/api/tarifas/${id}`);
  }

  crear(solicitud: GuardarTarifa): Observable<Tarifa> {
    return this.http.post<Tarifa>('/api/tarifas', solicitud);
  }

  actualizar(id: string, solicitud: GuardarTarifa): Observable<Tarifa> {
    return this.http.patch<Tarifa>(`/api/tarifas/${id}`, solicitud);
  }

  cambiarEstado(id: string, activa: boolean): Observable<Tarifa> {
    return this.http.patch<Tarifa>(`/api/tarifas/${id}/estado`, { activa });
  }
}
