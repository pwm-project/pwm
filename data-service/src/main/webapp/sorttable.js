/*
 * Password Management Servlets (PWM)
 * http://www.pwm-project.org
 *
 * Copyright (c) 2006-2009 Novell, Inc.
 * Copyright (c) 2009-2023 The PWM Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Minimal table sorting for the telemetry viewer.  Click a column header in any table.sortable to sort by that
 * column; click again to reverse.  Cells with a data-sort attribute are sorted numerically by that value.
 */
(function () {
    'use strict';

    function cellValue(row, index) {
        var cell = row.cells[index];
        if (!cell) {
            return '';
        }
        var sortValue = cell.getAttribute('data-sort');
        return sortValue !== null ? Number(sortValue) : cell.textContent.trim().toLowerCase();
    }

    function sortTable(table, header, index) {
        var body = table.tBodies[0];
        if (!body) {
            return;
        }

        var ascending = header.getAttribute('aria-sort') !== 'ascending';
        var headers = table.tHead.rows[0].cells;
        for (var i = 0; i < headers.length; i++) {
            headers[i].removeAttribute('aria-sort');
        }
        header.setAttribute('aria-sort', ascending ? 'ascending' : 'descending');

        var rows = Array.prototype.slice.call(body.rows);
        rows.sort(function (a, b) {
            var va = cellValue(a, index);
            var vb = cellValue(b, index);
            var result = va < vb ? -1 : (va > vb ? 1 : 0);
            return ascending ? result : -result;
        });
        rows.forEach(function (row) {
            body.appendChild(row);
        });
    }

    function init() {
        var tables = document.querySelectorAll('table.sortable');
        Array.prototype.forEach.call(tables, function (table) {
            if (!table.tHead || !table.tHead.rows.length) {
                return;
            }
            var headers = table.tHead.rows[0].cells;
            Array.prototype.forEach.call(headers, function (header, index) {
                header.addEventListener('click', function () {
                    sortTable(table, header, index);
                });
            });
        });
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
})();
