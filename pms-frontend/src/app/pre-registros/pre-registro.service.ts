import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export interface PreRegistroResumen {
  id: string;
  codigoConfirmacion: string;
  fechaEntrada: string;
  estado: string;
  llegadaEstimada: string | null;
}

@Injectable({ providedIn: 'root' })
export class PreRegistroService {
  private readonly http = inject(HttpClient);

  listar(estado?: string): Observable<PreRegistroResumen[]> {
    let parametros = new HttpParams();
    if (estado) parametros = parametros.set('estado', estado);
    return this.http.get<PreRegistroResumen[]>('/api/pre-registros', { params: parametros });
  }
}
