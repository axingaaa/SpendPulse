/* SpendPulse - Vue 3 SPA (no build step required) */
const { createApp } = Vue;

const API = {
    async request(url, options) {
        const res = await fetch(url, options);
        if (!res.ok) {
            const body = await res.json().catch(() => ({}));
            throw new Error(body.error || ('HTTP ' + res.status));
        }
        return res.json();
    },
    get(url) { return this.request(url); },
    post(url, body) {
        return this.request(url, {
            method: 'POST', headers: { 'Content-Type': 'application/json' },
            body: body === undefined ? undefined : JSON.stringify(body)
        });
    },
    del(url) { return this.request(url, { method: 'DELETE' }); }
};

const AXIS = '#64748b';
const GRID = 'rgba(148,163,184,.10)';
const tooltipStyle = {
    backgroundColor: 'rgba(12,20,36,.96)', borderColor: '#334a70', borderWidth: 1,
    textStyle: { color: '#e2e8f0', fontSize: 11 }, padding: [9, 12],
    extraCssText: 'box-shadow:0 10px 32px rgba(0,0,0,.5);border-radius:9px;max-width:340px;'
};

createApp({
    data() {
        const today = new Date();
        const iso = new Date(today.getTime() - today.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
        return {
            loading: false, saving: false, toast: '', toastType: 'ok', toastTimer: null,
            viewYear: today.getFullYear(), viewMonth: today.getMonth() + 1,
            yearOptions: [today.getFullYear() - 1, today.getFullYear(), today.getFullYear() + 1],
            modes: [
                { key: 'PURE_TRACKING', label: '纯记账', tip: '不启用红黄灯，突出分类构成与流水' },
                { key: 'BALANCED_PLANNING', label: '财务规划', tip: '默认：按时间进度评估消耗速度' },
                { key: 'STRICT_FRUGALITY', label: '省吃俭用', tip: '强制预留 20% 储蓄安全垫，预警阈值收紧' }
            ],
            a: {}, overview: { months: [], annualBudget: 0, sumMonthlyBudgets: 0, difference: 0, overAllocated: false },
            recentExpenses: [], dailyReports: [], monthlyReports: [], categories: [],
            compensatedReports: 0, reportTab: 'daily', klineIncludeFixed: false,
            form: { itemName: '', amount: null, category: '餐饮美食', isFixed: false, expenseDate: iso },
            budgetModal: false, confirmReset: false,
            annualForm: { amount: 60000 },
            monthForm: { month: today.getMonth() + 1, amount: 5000, reserve: 0 },
            burnChart: null, klineChart: null
        };
    },

    computed: {
        healthClass() {
            return {
                GREEN: 'health-green', YELLOW: 'health-yellow',
                RED: 'health-red', NEUTRAL: 'health-neutral'
            }[this.a.healthStatus] || 'health-neutral';
        },
        statusEn() {
            return { GREEN: 'GREEN / 充足', YELLOW: 'YELLOW / 刚好', RED: 'RED / 不够花', NEUTRAL: 'NEUTRAL / 中性' }[this.a.healthStatus] || '—';
        }
    },

    mounted() {
        window.addEventListener('resize', () => {
            if (this.burnChart) this.burnChart.resize();
            if (this.klineChart) this.klineChart.resize();
        });
        this.loadDashboard();
    },

    methods: {
        money(v) { return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }); },
        fmt2(v) { return Number(v || 0).toFixed(2); },
        pct(v) { return (Number(v || 0) * 100).toFixed(1) + '%'; },
        clampPct(v) { return Math.min(100, Math.max(0, Number(v || 0) * 100)) + '%'; },
        paceWidth(v) {
            const base = Math.max(Number(this.a.currentDailyPace || 0), Number(this.a.last7DailyPace || 0),
                Number(this.a.initialDailyBudget || 0), 1);
            return Math.min(100, Number(v || 0) / base * 100) + '%';
        },
        catColor(c) {
            const i = this.categories.indexOf(c);
            return 'cat-' + (i < 0 ? 8 : i);
        },
        statusChip(s) { return 'chip-' + (s || 'NEUTRAL'); },
        toastMsg(msg, type) {
            this.toast = msg; this.toastType = type || 'ok';
            clearTimeout(this.toastTimer);
            this.toastTimer = setTimeout(() => { this.toast = ''; }, 3200);
        },

        async loadDashboard() {
            this.loading = true;
            try {
                const d = await API.get('/api/dashboard?year=' + this.viewYear + '&month=' + this.viewMonth);
                this.a = d.analytics || {};
                this.a.modeLabel = (this.modes.find(m => m.key === this.a.mode) || {}).label || '';
                this.recentExpenses = d.recentExpenses || [];
                this.dailyReports = d.dailyReports || [];
                this.monthlyReports = d.monthlyReports || [];
                this.categories = d.categories || [];
                this.compensatedReports = d.compensatedReports || 0;
                this.overview = this.a.budgetOverview || this.overview;
                this.annualForm.amount = Number(this.a.annualBudget || 60000);
                this.syncMonthForm();
                this.$nextTick(() => this.renderCharts());
            } catch (e) {
                this.toastMsg('数据加载失败：' + e.message, 'error');
            } finally {
                this.loading = false;
            }
        },

        syncMonthForm() {
            const m = (this.overview.months || []).find(x => x.month === this.monthForm.month);
            if (m) {
                this.monthForm.amount = Number(m.amount);
                this.monthForm.reserve = Number(m.fixedExpenseReserve || 0);
            }
        },
        openBudget() { this.annualForm.amount = Number(this.a.annualBudget || 60000); this.syncMonthForm(); this.budgetModal = true; },

        async submitExpense() {
            if (!this.form.itemName || !(this.form.amount > 0)) return;
            this.saving = true;
            try {
                await API.post('/api/expenses', this.form);
                this.form.itemName = ''; this.form.amount = null; this.form.isFixed = false;
                await this.loadDashboard();
                this.toastMsg('已记账，全部指标与图表已实时重算');
            } catch (e) { this.toastMsg(e.message, 'error'); }
            finally { this.saving = false; }
        },
        async removeExpense(id) {
            if (!window.confirm('确定删除这笔误记的消费记录？')) return;
            try { await API.del('/api/expenses/' + id); await this.loadDashboard(); this.toastMsg('已删除并重新计算指标'); }
            catch (e) { this.toastMsg(e.message, 'error'); }
        },
        async switchMode(mode) {
            if (this.a.mode === mode) return;
            try {
                await API.post('/api/config/mode', { year: this.viewYear, mode });
                await this.loadDashboard();
                this.toastMsg('已切换至「' + (this.modes.find(m => m.key === mode) || {}).label + '」模式');
            } catch (e) { this.toastMsg(e.message, 'error'); }
        },
        async saveAnnual() {
            try {
                await API.post('/api/config/annual', { year: this.viewYear, amount: this.annualForm.amount });
                await this.loadDashboard(); this.toastMsg('年度预算已更新，12 个月均摊额度已重算');
            } catch (e) { this.toastMsg(e.message, 'error'); }
        },
        async saveMonthly() {
            try {
                await API.post('/api/config/monthly', {
                    year: this.viewYear, month: this.monthForm.month,
                    amount: this.monthForm.amount, fixedExpenseReserve: this.monthForm.reserve
                });
                await this.loadDashboard(); this.toastMsg('月预算已保存，剩余月份均摊建议额度已重算');
            } catch (e) { this.toastMsg(e.message, 'error'); }
        },
        async checkReports() {
            try { const r = await API.post('/api/reports/compensate'); await this.loadDashboard(); this.toastMsg('补偿检查完成，新增 ' + r.created + ' 份报表'); }
            catch (e) { this.toastMsg(e.message, 'error'); }
        },
        async resetAll() {
            try {
                await API.post('/api/reset');
                this.confirmReset = false;
                this.viewYear = new Date().getFullYear(); this.viewMonth = new Date().getMonth() + 1;
                await this.loadDashboard(); this.toastMsg('账本已清空，可以开始真实记账了');
            } catch (e) { this.toastMsg(e.message, 'error'); }
        },
        toggleKlineFixed() { this.klineIncludeFixed = !this.klineIncludeFixed; this.$nextTick(() => this.renderKline()); },

        /* ---------------- ECharts ---------------- */
        ensureCharts() {
            const burnEl = document.getElementById('burnChart');
            const klineEl = document.getElementById('klineChart');
            if (burnEl && !this.burnChart) this.burnChart = echarts.init(burnEl, null, { renderer: 'canvas' });
            if (klineEl && !this.klineChart) this.klineChart = echarts.init(klineEl, null, { renderer: 'canvas' });
        },
        renderCharts() { this.ensureCharts(); this.renderBurn(); this.renderKline(); },

        renderBurn() {
            if (!this.burnChart || !this.a.burnLabels) return;
            const a = this.a;
            const fmt = v => v == null ? '—' : '¥' + this.money(v);
            this.burnChart.setOption({
                backgroundColor: 'transparent',
                animationDuration: 600,
                tooltip: Object.assign({
                    trigger: 'axis', axisPointer: { type: 'line', lineStyle: { color: '#475569' } },
                    formatter: p => {
                        if (!p || !p.length) return '';
                        let s = '<b style="color:#cbd5e1">' + p[0].axisValue + '</b>';
                        p.forEach(x => {
                            if (x.value == null) return;
                            s += '<br><span style="display:inline-block;width:7px;height:7px;border-radius:50%;background:' + x.color + ';margin-right:6px"></span>'
                                + x.seriesName + '：<b>' + fmt(x.value) + '</b>';
                        });
                        return s;
                    }
                }, tooltipStyle),
                legend: { data: ['理想匀速消耗', '实际累计支出', '月底预测'], top: 4, right: 4, itemWidth: 16, itemHeight: 3, textStyle: { color: '#94a3b8', fontSize: 10 } },
                grid: { left: 62, right: 18, top: 36, bottom: 30 },
                xAxis: {
                    type: 'category', data: a.burnLabels, boundaryGap: false,
                    axisLine: { lineStyle: { color: '#2a3a56' } }, axisTick: { show: false },
                    axisLabel: { color: AXIS, fontSize: 10, interval: Math.max(0, Math.ceil(a.daysInMonth / 10) - 1) }
                },
                yAxis: {
                    type: 'value', name: '¥', nameTextStyle: { color: AXIS, fontSize: 10 },
                    axisLine: { show: false }, axisTick: { show: false },
                    axisLabel: { color: AXIS, fontSize: 10, formatter: v => v >= 1000 ? (v / 1000) + 'k' : v },
                    splitLine: { lineStyle: { color: GRID } }
                },
                series: [
                    {
                        name: '理想匀速消耗', type: 'line', data: a.idealLine, symbol: 'none',
                        lineStyle: { color: '#64748b', width: 2, type: 'dashed' }
                    },
                    {
                        name: '实际累计支出', type: 'line', data: a.actualLine, symbol: 'none', smooth: .25,
                        lineStyle: { color: '#818cf8', width: 3 },
                        areaStyle: {
                            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                                { offset: 0, color: 'rgba(99,102,241,.36)' }, { offset: 1, color: 'rgba(99,102,241,.02)' }
                            ])
                        },
                        markPoint: {
                            symbolSize: 42, label: { color: '#fff', fontSize: 10, formatter: '今' },
                            itemStyle: { color: '#6366f1' },
                            data: [{ coord: [a.statDay - 1, a.elasticSpent] }]
                        }
                    },
                    {
                        name: '月底预测', type: 'line', data: a.forecastLine, symbol: 'none',
                        lineStyle: { color: '#f59e0b', width: 2, type: 'dashed' }
                    }
                ]
            }, true);
        },

        renderKline() {
            if (!this.klineChart || !this.a.burnLabels) return;
            const a = this.a;
            const data = this.klineIncludeFixed ? a.candlesticksAll : a.candlesticks;
            const ma = this.klineIncludeFixed ? a.ma5All : a.ma5;
            const details = a.dailyTotals || [];
            this.klineChart.setOption({
                backgroundColor: 'transparent',
                animationDuration: 500,
                tooltip: Object.assign({
                    trigger: 'axis', axisPointer: { type: 'cross', crossStyle: { color: '#475569' } },
                    formatter: p => {
                        const c = (p || []).find(x => x.seriesType === 'candlestick');
                        if (!c) return '';
                        const i = c.dataIndex;
                        const v = c.data.value || [0, 0, 0, 0];
                        const t = details[i] || {};
                        const row = (k, val, color) => '<span style="color:#94a3b8">' + k + '</span> <b style="color:' + (color || '#e2e8f0') + '">¥' + this.money(val) + '</b>';
                        let s = '<b style="color:#cbd5e1">' + a.year + '-' + String(a.month).padStart(2, '0') + '-' + String(i + 1).padStart(2, '0') + '</b>'
                            + ' <span style="color:' + (c.data.overBudget ? '#f87171' : '#4ade80') + '">'
                            + (c.data.overBudget ? '● 超标日' : '● 达标日') + '</span>'
                            + '<div style="display:grid;grid-template-columns:auto auto;gap:2px 16px;margin-top:7px">'
                            + '<div>' + row('开盘·首笔', v[0]) + '</div><div>' + row('收盘·末笔', v[1]) + '</div>'
                            + '<div>' + row('最高单笔', v[3], '#f87171') + '</div><div>' + row('最低单笔', v[2], '#4ade80') + '</div>'
                            + '<div>' + row('当日总支出', t.total) + '</div><div>' + row('初始日均', a.initialDailyBudget, '#94a3b8') + '</div>'
                            + '</div><div style="color:#64748b;margin-top:6px">' + (t.count || 0) + ' 笔 · 固定 ¥' + this.money(t.fixedTotal) + ' · 弹性 ¥' + this.money(t.elasticTotal) + '</div>';
                        if (t.items && t.items.length) {
                            s += '<div style="border-top:1px solid #263a58;margin-top:6px;padding-top:5px;color:#94a3b8">'
                                + t.items.slice(0, 6).map(x => x.name + ' ¥' + this.money(x.amount)).join('<br>') + '</div>';
                        }
                        const ma5 = (p || []).find(x => x.seriesName === 'MA5');
                        if (ma5 && ma5.value != null) s += '<div style="color:#38bdf8;margin-top:5px">MA5 ¥' + this.money(ma5.value) + '</div>';
                        return s;
                    }
                }, tooltipStyle),
                legend: { data: ['日消费 K 线', 'MA5'], top: 4, right: 4, itemWidth: 16, itemHeight: 3, textStyle: { color: '#94a3b8', fontSize: 10 } },
                grid: { left: 62, right: 18, top: 36, bottom: 48 },
                xAxis: {
                    type: 'category', data: a.burnLabels, boundaryGap: true,
                    axisLine: { lineStyle: { color: '#2a3a56' } }, axisTick: { show: false },
                    axisLabel: { color: AXIS, fontSize: 10, interval: Math.max(0, Math.ceil(a.daysInMonth / 10) - 1) },
                    splitLine: { show: false }
                },
                yAxis: {
                    type: 'value', scale: true, name: '¥', nameTextStyle: { color: AXIS, fontSize: 10 },
                    axisLine: { show: false }, axisTick: { show: false },
                    axisLabel: { color: AXIS, fontSize: 10 },
                    splitLine: { lineStyle: { color: GRID } }
                },
                dataZoom: [
                    { type: 'inside', start: 0, end: 100 },
                    {
                        type: 'slider', start: 0, end: 100, height: 14, bottom: 8,
                        borderColor: '#1e2b44', backgroundColor: '#0c1526', fillerColor: 'rgba(99,102,241,.18)',
                        handleStyle: { color: '#6366f1' }, textStyle: { color: '#64748b', fontSize: 9 },
                        dataBackground: { lineStyle: { color: '#334a70' }, areaStyle: { color: '#1c2a42' } }
                    }
                ],
                series: [
                    { name: '日消费 K 线', type: 'candlestick', data: data, barMaxWidth: 14 },
                    { name: 'MA5', type: 'line', data: ma, symbol: 'none', smooth: true, lineStyle: { color: '#38bdf8', width: 2 } }
                ]
            }, true);
        }
    }
}).mount('#app');
