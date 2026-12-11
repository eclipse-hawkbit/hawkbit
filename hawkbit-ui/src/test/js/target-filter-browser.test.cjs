/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
const {test} = require('node:test');
const assert = require('node:assert/strict');

test('raw target filters support keyboard completion, preview and recovery', {
    skip: !process.env.HAWKBIT_TEST_UI_URL, timeout: 60000
}, async () => {
    const {chromium, request} = require('playwright-core');
    const username = process.env.HAWKBIT_TEST_USER ?? 'admin';
    const password = process.env.HAWKBIT_TEST_PASSWORD ?? 'admin';
    const api = await request.newContext({
        baseURL: process.env.HAWKBIT_TEST_API_URL ?? 'http://localhost:8080',
        httpCredentials: {username, password},
        extraHTTPHeaders: {Accept: 'application/json'}
    });
    const suffix = Date.now();
    const id = 'filter-gateway-' + suffix;
    const otherId = 'filter-spare-' + suffix;
    const name = 'Gateway North "west"* ' + suffix;
    const browser = await chromium.launch();
    try {
        const created = await api.post('/rest/v1/targets', {
            data: [{controllerId: id, name}, {controllerId: otherId, name: 'Spare ' + suffix}]
        });
        assert.ok(created.ok(), await created.text());
        const page = await browser.newPage();
        page.setDefaultTimeout(10000);
        await page.goto(new URL('/targets', process.env.HAWKBIT_TEST_UI_URL).href);
        await page.locator('input[name="username"]').fill(username);
        await page.locator('input[name="password"]').fill(password);
        await page.locator('input[name="password"]').press('Enter');
        await page.getByRole('button', {name: 'Toggle Search'}).click();
        const field = page.getByRole('combobox', {name: 'Raw Filter'});
        const popup = page.getByRole('listbox', {name: 'Filter suggestions'});
        const status = page.locator('.target-filter-status');
        const row = controllerId => page.getByText(controllerId, {exact: true}).filter({visible: true}).first();

        await field.fill('upd');
        await popup.getByRole('option', {name: 'updateStatus Field'}).waitFor();
        await field.press('ArrowDown');
        await field.press('Enter');
        assert.equal(await field.inputValue(), 'updateStatus');
        await field.press('Escape');
        await popup.waitFor({state: 'hidden'});

        await field.fill('updateStatus==P and name!=spare');
        const caret = 'updateStatus==P'.length;
        await field.evaluate((input, position) => input.setSelectionRange(position - 1, position - 1), caret);
        await field.press('ArrowRight');
        await popup.getByRole('option', {name: 'PENDING Update status'}).waitFor();
        await field.press('ArrowDown');
        await field.press('Tab');
        assert.equal(await field.inputValue(), 'updateStatus==PENDING and name!=spare');
        assert.equal(await field.evaluate(input => input === document.activeElement), false);

        // Delay the lookup until after a local suggestion has been highlighted.
        const {promise: lookupMayFinish, resolve: releaseLookup} = Promise.withResolvers();
        const {promise: lookupStarted, resolve: markLookupStarted} = Promise.withResolvers();
        const holdLookup = async route => {
            if (route.request().postData()?.includes('"suggestValues"')) {
                markLookupStarted();
                await lookupMayFinish;
            }
            await route.continue();
        };
        await page.route('**/*', holdLookup);
        try {
            await field.fill('name==Gate');
            const andOption = popup.getByRole('option', {name: 'and Both conditions must match'});
            await andOption.waitFor();
            await field.press('ArrowDown');
            assert.equal(await andOption.getAttribute('aria-selected'), 'true');
            await lookupStarted;
            releaseLookup();
            await popup.getByRole('option', {name: name + ' Existing value', exact: true}).waitFor();
            assert.equal(await andOption.getAttribute('aria-selected'), 'true');
            await field.press('Enter');
            assert.equal(await field.inputValue(), 'name==Gate and ');
        } finally {
            releaseLookup();
            await page.unroute('**/*', holdLookup);
        }

        await field.fill('name==Gateway N');
        await popup.getByRole('option', {name: name + ' Existing value', exact: true}).click();
        assert.equal(await field.inputValue(), 'name==' + JSON.stringify(name.replace('*', '\\*')));
        await status.getByText('Filter applied.').waitFor();
        await row(id).waitFor();
        await row(otherId).waitFor({state: 'hidden'});

        await field.fill('name==');
        await status.getByText('Finish the expression to preview results.').waitFor();
        await row(id).waitFor();
        await field.press('Enter');
        await status.getByText(/^Invalid filter\./).waitFor();
        assert.equal(await field.inputValue(), 'name==');
        await row(id).waitFor();

        await field.fill('controllerId==' + otherId);
        await field.press('Enter');
        await status.getByText('Filter applied.').waitFor();
        await row(otherId).waitFor();
        assert.equal(new URL(page.url()).searchParams.get('q'), 'controllerId==' + otherId);

        await field.fill('controllerId==' + id);
        await page.getByRole('button', {name: 'Search', exact: true}).click();
        await row(id).waitFor();
        assert.equal(new URL(page.url()).searchParams.get('q'), 'controllerId==' + id);

        await page.getByRole('button', {name: 'Reset', exact: true}).click();
        await page.waitForURL(url => !url.searchParams.has('q'));
        assert.equal(await field.inputValue(), '');
        await row(otherId).waitFor();
        await page.reload();
        await row(id).waitFor();
        await row(otherId).waitFor();
    } finally {
        await browser.close();
        await api.delete('/rest/v1/targets/' + id);
        await api.delete('/rest/v1/targets/' + otherId);
        await api.dispose();
    }
});
