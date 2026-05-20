import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { NoopAnimationsModule } from '@angular/platform-browser/animations';
import { of, throwError } from 'rxjs';

import { MyOrdersComponent } from './my-orders.component';
import { ApiService, OrderDTO } from '../../../core/services/api.service';
import { AuthService } from '../../../core/services/auth.service';

// ─── Helpers ────────────────────────────────────────────────────────────────

function makeOrder(overrides: Partial<OrderDTO> = {}): OrderDTO {
  return {
    id: 'aaaaaaaa-0000-0000-0000-000000000001',
    userId: 'bbbbbbbb-0000-0000-0000-000000000001',
    status: 'CONFIRMED',
    createdAt: '2024-01-15T10:30:00Z',
    updatedAt: '2024-01-15T10:30:00Z',
    lineItems: [
      { productId: 'cccccccc-0000-0000-0000-000000000001', quantity: 2 }
    ],
    ...overrides
  };
}

// ─── Test Suite ─────────────────────────────────────────────────────────────

describe('MyOrdersComponent', () => {
  let component: MyOrdersComponent;
  let fixture: ComponentFixture<MyOrdersComponent>;
  let apiServiceSpy: jasmine.SpyObj<ApiService>;
  let authServiceSpy: jasmine.SpyObj<AuthService>;

  beforeEach(async () => {
    apiServiceSpy = jasmine.createSpyObj<ApiService>('ApiService', ['getMyOrders', 'getAllOrders']);
    authServiceSpy = jasmine.createSpyObj<AuthService>('AuthService', ['hasRole']);
    authServiceSpy.hasRole.and.returnValue(false);

    await TestBed.configureTestingModule({
      imports: [
        MyOrdersComponent,
        NoopAnimationsModule
      ],
      providers: [
        { provide: ApiService, useValue: apiServiceSpy },
        { provide: AuthService, useValue: authServiceSpy }
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(MyOrdersComponent);
    component = fixture.componentInstance;
  });

  // ═══════════════════════════════════════════════════════════════════════════
  // Table renders correct rows from API response
  // ═══════════════════════════════════════════════════════════════════════════

  describe('when the API returns a list of orders', () => {
    const mockOrders: OrderDTO[] = [
      makeOrder({
        id: 'aaaaaaaa-0000-0000-0000-000000000101',
        status: 'CONFIRMED',
        createdAt: '2024-03-10T14:00:00Z',
        lineItems: [
          { productId: 'p1', quantity: 1 },
          { productId: 'p2', quantity: 1 },
          { productId: 'p3', quantity: 1 }
        ]
      }),
      makeOrder({
        id: 'aaaaaaaa-0000-0000-0000-000000000102',
        status: 'PENDING',
        createdAt: '2024-02-20T09:15:00Z',
        lineItems: [
          { productId: 'p2', quantity: 1 }
        ]
      })
    ];

    beforeEach(fakeAsync(() => {
      apiServiceSpy.getMyOrders.and.returnValue(of(mockOrders));
      fixture.detectChanges();
      tick();
      fixture.detectChanges();
    }));

    it('should call getMyOrders on init', () => {
      expect(apiServiceSpy.getMyOrders).toHaveBeenCalledTimes(1);
    });

    it('should render one table row per order', () => {
      const rows = fixture.debugElement.queryAll(By.css('tr[mat-row]'));
      expect(rows.length).toBe(2);
    });

    it('should display a truncated Order ID in the first column', () => {
      const cells = fixture.debugElement.queryAll(By.css('td[mat-cell]'));
      expect(cells[0].nativeElement.textContent).toContain('aaaaaaaa');
    });

    it('should display the item count for each order', () => {
      const cells = fixture.debugElement.queryAll(By.css('td[mat-cell]'));
      // Non-admin columns: id, status, createdAt, itemCount, failureReason (5 per row)
      expect(cells[3].nativeElement.textContent.trim()).toBe('3');
      expect(cells[8].nativeElement.textContent.trim()).toBe('1');
    });

    it('should NOT show the empty-state message', () => {
      const emptyState = fixture.debugElement.query(By.css('.empty-state'));
      expect(emptyState).toBeNull();
    });

    it('should NOT show the error-state message', () => {
      const errorState = fixture.debugElement.query(By.css('.error-state'));
      expect(errorState).toBeNull();
    });
  });

  // ═══════════════════════════════════════════════════════════════════════════
  // Empty state — API returns an empty array
  // ═══════════════════════════════════════════════════════════════════════════

  describe('when the API returns an empty array', () => {
    beforeEach(fakeAsync(() => {
      apiServiceSpy.getMyOrders.and.returnValue(of([]));
      fixture.detectChanges();
      tick();
      fixture.detectChanges();
    }));

    it('should show the empty-state message', () => {
      const emptyState = fixture.debugElement.query(By.css('.empty-state'));
      expect(emptyState).not.toBeNull();
      expect(emptyState.nativeElement.textContent).toContain('No orders have been placed yet.');
    });

    it('should NOT render any table rows', () => {
      const rows = fixture.debugElement.queryAll(By.css('tr[mat-row]'));
      expect(rows.length).toBe(0);
    });

    it('should NOT show the error-state message', () => {
      const errorState = fixture.debugElement.query(By.css('.error-state'));
      expect(errorState).toBeNull();
    });

    it('should NOT show the table', () => {
      const table = fixture.debugElement.query(By.css('table[mat-table]'));
      expect(table).toBeNull();
    });
  });

  // ═══════════════════════════════════════════════════════════════════════════
  // Error state — API call fails
  // ═══════════════════════════════════════════════════════════════════════════

  describe('when the API call fails', () => {
    beforeEach(fakeAsync(() => {
      apiServiceSpy.getMyOrders.and.returnValue(
        throwError(() => new Error('Network error'))
      );
      fixture.detectChanges();
      tick();
      fixture.detectChanges();
    }));

    it('should show the error-state message', () => {
      const errorState = fixture.debugElement.query(By.css('.error-state'));
      expect(errorState).not.toBeNull();
      expect(errorState.nativeElement.textContent).toContain('Failed to load orders. Please try again.');
    });

    it('should NOT show the empty-state message', () => {
      const emptyState = fixture.debugElement.query(By.css('.empty-state'));
      expect(emptyState).toBeNull();
    });

    it('should NOT render any table rows', () => {
      const rows = fixture.debugElement.queryAll(By.css('tr[mat-row]'));
      expect(rows.length).toBe(0);
    });

    it('should NOT show the table', () => {
      const table = fixture.debugElement.query(By.css('table[mat-table]'));
      expect(table).toBeNull();
    });

    it('should set error flag to true', () => {
      expect(component.error).toBeTrue();
    });

    it('should set loading flag to false after failure', () => {
      expect(component.loading).toBeFalse();
    });
  });

  // ═══════════════════════════════════════════════════════════════════════════
  // Loading state
  // ═══════════════════════════════════════════════════════════════════════════

  describe('loading state', () => {
    it('should set loading to false after a successful response', fakeAsync(() => {
      apiServiceSpy.getMyOrders.and.returnValue(of([makeOrder()]));
      fixture.detectChanges();
      tick();
      fixture.detectChanges();

      expect(component.loading).toBeFalse();
    }));
  });
});
