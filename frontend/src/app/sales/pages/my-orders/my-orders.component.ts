import { Component, OnInit } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { MatTableModule } from '@angular/material/table';
import { MatProgressSpinnerModule } from '@angular/material/progress-spinner';
import { MatIconModule } from '@angular/material/icon';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { ApiService, OrderDTO } from '../../../core/services/api.service';
import { AuthService } from '../../../core/services/auth.service';

@Component({
  selector: 'app-my-orders',
  standalone: true,
  imports: [
    CommonModule,
    MatTableModule,
    MatProgressSpinnerModule,
    MatIconModule,
    MatCardModule,
    MatChipsModule,
    DatePipe
  ],
  template: `
    <div class="container">
      <h1>{{ isAdmin ? 'All Orders' : 'My Orders' }}</h1>
      <p class="subtitle" *ngIf="isAdmin">Showing all orders across all users.</p>

      <div *ngIf="loading" class="loading">
        <mat-spinner diameter="50"></mat-spinner>
      </div>

      <div *ngIf="!loading && error" class="error-state">
        <mat-icon class="error-icon">error_outline</mat-icon>
        <p>Failed to load orders. Please try again.</p>
      </div>

      <div *ngIf="!loading && !error && orders.length === 0" class="empty-state">
        <mat-icon class="empty-icon">receipt_long</mat-icon>
        <p>No orders have been placed yet.</p>
      </div>

      <table *ngIf="!loading && !error && orders.length > 0"
             mat-table [dataSource]="orders" class="orders-table">

        <ng-container matColumnDef="id">
          <th mat-header-cell *matHeaderCellDef>Order ID</th>
          <td mat-cell *matCellDef="let order">{{ order.id | slice:0:8 }}...</td>
        </ng-container>

        <ng-container matColumnDef="userId">
          <th mat-header-cell *matHeaderCellDef>User ID</th>
          <td mat-cell *matCellDef="let order">{{ order.userId | slice:0:8 }}...</td>
        </ng-container>

        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>Status</th>
          <td mat-cell *matCellDef="let order">
            <span [ngClass]="'status-' + order.status.toLowerCase()">{{ order.status }}</span>
          </td>
        </ng-container>

        <ng-container matColumnDef="createdAt">
          <th mat-header-cell *matHeaderCellDef>Date</th>
          <td mat-cell *matCellDef="let order">{{ order.createdAt | date:'medium' }}</td>
        </ng-container>

        <ng-container matColumnDef="itemCount">
          <th mat-header-cell *matHeaderCellDef>Items</th>
          <td mat-cell *matCellDef="let order">{{ order.lineItems.length }}</td>
        </ng-container>

        <ng-container matColumnDef="failureReason">
          <th mat-header-cell *matHeaderCellDef>Reason</th>
          <td mat-cell *matCellDef="let order">{{ order.failureReason ?? '—' }}</td>
        </ng-container>

        <tr mat-header-row *matHeaderRowDef="displayedColumns"></tr>
        <tr mat-row *matRowDef="let row; columns: displayedColumns;"></tr>
      </table>
    </div>
  `,
  styles: [`
    .container { max-width: 1000px; margin: 0 auto; padding: 20px; }
    h1 { margin-bottom: 4px; color: #333; }
    .subtitle { color: #666; margin-bottom: 24px; font-size: 14px; }
    .loading { display: flex; justify-content: center; padding: 60px; }
    .error-state, .empty-state {
      display: flex; flex-direction: column; align-items: center;
      padding: 60px 20px; color: #888; text-align: center;
    }
    .error-state { color: #d32f2f; }
    .error-icon, .empty-icon { font-size: 64px; width: 64px; height: 64px; margin-bottom: 16px; }
    .error-icon { color: #d32f2f; }
    .empty-icon { color: #bdbdbd; }
    .orders-table { width: 100%; }
    .status-confirmed { color: #388e3c; font-weight: bold; }
    .status-failed { color: #d32f2f; font-weight: bold; }
    .status-pending { color: #f57c00; font-weight: bold; }
  `]
})
export class MyOrdersComponent implements OnInit {
  orders: OrderDTO[] = [];
  loading = false;
  error = false;
  isAdmin = false;

  get displayedColumns(): string[] {
    return this.isAdmin
      ? ['id', 'userId', 'status', 'createdAt', 'itemCount', 'failureReason']
      : ['id', 'status', 'createdAt', 'itemCount', 'failureReason'];
  }

  constructor(
    private apiService: ApiService,
    private authService: AuthService
  ) {}

  ngOnInit(): void {
    this.isAdmin = this.authService.hasRole('ADMIN');
    this.loading = true;
    this.error = false;
    const obs = this.isAdmin ? this.apiService.getAllOrders() : this.apiService.getMyOrders();
    obs.subscribe({
      next: (orders) => { this.orders = orders; this.loading = false; },
      error: () => { this.error = true; this.loading = false; }
    });
  }
}
