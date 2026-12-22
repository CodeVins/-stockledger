import type { ReactNode } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { SessionProvider, useSession } from './auth/Session'
import Layout from './components/Layout'
import { LoginPage, SignupPage } from './pages/AuthPages'
import HomePage from './pages/HomePage'
import { Forbidden, MenuPage, MePage } from './pages/MePages'
import LedgerPage from './pages/stock/LedgerPage'
import MovementPage from './pages/stock/MovementPage'
import PurchaseOrderPrintPage from './pages/purchase/PurchaseOrderPrintPage'
import OpeningPage from './pages/stock/OpeningPage'
import StocksPage from './pages/stock/StocksPage'
import { ItemDetailPage, ItemsPage, MembersPage, SuppliersPage, WarehousesPage } from './pages/master/MasterPages'
import PurchaseOrderDetailPage from './pages/purchase/PurchaseOrderDetailPage'
import PurchaseOrderFormPage from './pages/purchase/PurchaseOrderFormPage'
import PurchaseOrdersPage from './pages/purchase/PurchaseOrdersPage'
import { ReceiptPage, ReceivingListPage } from './pages/purchase/ReceivingPages'
import ImportPage from './pages/master/ImportPage'
import ReportPage from './pages/ReportPage'
import { CountDetailPage, CountListPage } from './pages/count/CountPages'
import { TransferDetailPage, TransferFormPage, TransfersPage } from './pages/transfer/TransferPages'

function RequireLogin({ children }: { children: ReactNode }) {
  const { me } = useSession()
  return me ? children : <Navigate to="/login" replace />
}

/** 역할이 못 쓰는 화면은 주소로 들어와도 "권한 없음". */
function Manager({ children }: { children: ReactNode }) {
  return useSession().isManager ? children : <Forbidden />
}
function Owner({ children }: { children: ReactNode }) {
  return useSession().isOwner ? children : <Forbidden />
}

export default function App() {
  return (
    <BrowserRouter>
      <SessionProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/signup" element={<SignupPage />} />
          {/* 인쇄 화면은 메뉴(Layout) 없이 종이 모양만 */}
          <Route path="/purchase-orders/:id/print" element={<RequireLogin><Manager><PurchaseOrderPrintPage /></Manager></RequireLogin>} />
          <Route element={<RequireLogin><Layout /></RequireLogin>}>
            <Route path="/" element={<HomePage />} />
            <Route path="/move/issue" element={<MovementPage key="issue" kind="issue" />} />
            <Route path="/move/disposal" element={<MovementPage key="disposal" kind="disposal" />} />
            <Route path="/move/return" element={<MovementPage key="return" kind="return" />} />
            <Route path="/stocks" element={<StocksPage />} />
            <Route path="/stocks/opening" element={<Manager><OpeningPage /></Manager>} />
            <Route path="/stocks/:itemId/ledger" element={<LedgerPage />} />
            <Route path="/activity" element={<Manager><LedgerPage key="activity" /></Manager>} />
            <Route path="/receiving" element={<ReceivingListPage />} />
            <Route path="/receiving/:id" element={<ReceiptPage />} />
            <Route path="/purchase-orders" element={<Manager><PurchaseOrdersPage /></Manager>} />
            <Route path="/purchase-orders/new" element={<Manager><PurchaseOrderFormPage /></Manager>} />
            <Route path="/purchase-orders/:id" element={<PurchaseOrderDetailPage />} />
            <Route path="/transfers" element={<TransfersPage />} />
            <Route path="/transfers/new" element={<TransferFormPage />} />
            <Route path="/transfers/:id" element={<TransferDetailPage />} />
            <Route path="/counts" element={<CountListPage />} />
            <Route path="/counts/:id" element={<CountDetailPage />} />
            <Route path="/reports/monthly" element={<Manager><ReportPage /></Manager>} />
            <Route path="/items" element={<Manager><ItemsPage /></Manager>} />
            <Route path="/items/import" element={<Manager><ImportPage /></Manager>} />
            <Route path="/items/:id" element={<Manager><ItemDetailPage /></Manager>} />
            <Route path="/suppliers" element={<Manager><SuppliersPage /></Manager>} />
            <Route path="/warehouses" element={<Manager><WarehousesPage /></Manager>} />
            <Route path="/members" element={<Owner><MembersPage /></Owner>} />
            <Route path="/me" element={<MePage />} />
            <Route path="/menu" element={<MenuPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </SessionProvider>
    </BrowserRouter>
  )
}
