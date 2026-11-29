import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type EstadoRetencion = 'ACTIVA' | 'CONSUMIDA' | 'EXPIRADA' | 'LIBERADA';

export interface Retencion {
  id: string;
  habitacionId: string;
  fechaEntrada: string;
  fechaSalida: string;
  estado: EstadoRetencion;
  creadaEn: string;
  expiraEn: string;
  reservaId: string | null;
  segundosRestantes: number;
}

export interface CrearRetencion {
  operacionId: string;
  habitacionId: string;
  fechaEntrada: string;
  fechaSalida: string;
}

@Injectable({ providedIn: 'root' })
export class RetencionService {
  private readonly http = inject(HttpClient);

  crear(solicitud: CrearRetencion): Observable<Retencion> {
    return this.http.post<Retencion>('/api/retenciones', solicitud);
  }

  obtener(id: string): Observable<Retencion> {
    return this.http.get<Retencion>(`/api/retenciones/${id}`);
  }

  liberar(id: string): Observable<Retencion> {
    return this.http.post<Retencion>(`/api/retenciones/${id}/liberar`, {});
  }
}
