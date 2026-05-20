import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthResponse, LoginRequest } from '../models/auth.models';

export interface ProductDTO {
  id?: string;  // UUID
  sku: string;
  name: string;
  unitPrice: number;
  stockQuantity: number;
  minStockLevel?: number;
  active?: boolean;
  version?: number;
}

export interface CreateProductRequest {
  sku: string;
  name: string;
  unitPrice: number;
  stockQuantity?: number;
  minStockLevel?: number;
}

export interface UpdateProductRequest {
  name: string;
  unitPrice: number;
  minStockLevel?: number;
}

export interface PurchaseRequest {
  productId: string;  // UUID
  quantity: number;
  unitCost: number;
}

export interface PurchaseResponse {
  id: string;
  productId: string;
  sku: string;
  productName: string;
  quantityAdded: number;
  unitCost: number;
  purchasedAt: string;
  newStockQuantity: number;
}

export interface CreateOrderRequest {
  items: OrderLineItemRequest[];
}

export interface OrderLineItemRequest {
  productId: string;  // UUID
  quantity: number;
}

export interface OrderDTO {
  id: string;
  userId: string;
  status: string;  // PENDING | CONFIRMED | FAILED
  failureReason?: string;
  createdAt: string;
  updatedAt: string;
  lineItems: OrderLineItemDTO[];
}

export interface OrderLineItemDTO {
  productId: string;
  quantity: number;
}

@Injectable({
  providedIn: 'root'
})
export class ApiService {
  private apiUrl = environment.apiUrl;

  constructor(private http: HttpClient) {}

  // Auth endpoints
  login(request: LoginRequest): Observable<AuthResponse> {
    return this.http.post<AuthResponse>(`${this.apiUrl}/auth/login`, request);
  }

  // Product endpoints
  getProducts(): Observable<ProductDTO[]> {
    return this.http.get<ProductDTO[]>(`${this.apiUrl}/products`);
  }

  getProduct(id: string): Observable<ProductDTO> {
    return this.http.get<ProductDTO>(`${this.apiUrl}/products/${id}`);
  }

  createProduct(request: CreateProductRequest): Observable<ProductDTO> {
    return this.http.post<ProductDTO>(`${this.apiUrl}/products`, request);
  }

  updateProduct(id: string, request: UpdateProductRequest): Observable<ProductDTO> {
    return this.http.put<ProductDTO>(`${this.apiUrl}/products/${id}`, request);
  }

  toggleProductActive(id: string): Observable<ProductDTO> {
    return this.http.patch<ProductDTO>(`${this.apiUrl}/products/${id}/toggle-active`, {});
  }

  // Inventory endpoints
  purchaseStock(request: PurchaseRequest): Observable<PurchaseResponse> {
    return this.http.post<PurchaseResponse>(`${this.apiUrl}/inventory/purchase`, request);
  }

  getPurchaseHistory(): Observable<PurchaseResponse[]> {
    return this.http.get<PurchaseResponse[]>(`${this.apiUrl}/inventory/purchases`);
  }

  // Order endpoints
  createOrder(request: CreateOrderRequest): Observable<OrderDTO> {
    return this.http.post<OrderDTO>(`${this.apiUrl}/orders`, request);
  }

  getMyOrders(): Observable<OrderDTO[]> {
    return this.http.get<OrderDTO[]>(`${this.apiUrl}/orders/my-orders`);
  }

  getAllOrders(): Observable<OrderDTO[]> {
    return this.http.get<OrderDTO[]>(`${this.apiUrl}/orders`);
  }

  getOrder(id: string): Observable<OrderDTO> {
    return this.http.get<OrderDTO>(`${this.apiUrl}/orders/${id}`);
  }
}
