import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type EstadoLimpieza = 'SUCIA' | 'EN_LIMPIEZA' | 'LIMPIA' | 'INSPECCIONADA';

export interface TareaLimpieza {
  habitacionId: string;
  numero: string;
  piso: number;
  estado: EstadoLimpieza;
  proximaLlegadaConfirmada: string | null;
}

@Injectable({ providedIn: 'root' })
export class LimpiezaService {
  private readonly http = inject(HttpClient);

  listar(): Observable<TareaLimpieza[]> {
    return this.http.get<TareaLimpieza[]>('/api/limpieza');
  }

  cambiarEstado(habitacionId: string, estado: EstadoLimpieza): Observable<TareaLimpieza> {
    return this.http.patch<TareaLimpieza>(`/api/habitaciones/${habitacionId}/estado-limpieza`, { estado });
  }
}
