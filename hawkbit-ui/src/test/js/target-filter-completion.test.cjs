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
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const context = vm.createContext({window: {}});
vm.runInContext(fs.readFileSync(path.join(__dirname, '../../main/resources/META-INF/resources/frontend/target-filter-completion.js'), 'utf8'), context);
const evaluate = expression => vm.runInContext(expression, context);
const complete = evaluate('targetFilterSuggestions');
const lookupFields = new Set(['name', 'controllerid', 'assignedds.version']);
const suggest = (query, caret = query.length) => complete(query, caret, lookupFields);
const values = (query, caret) => Array.from(suggest(query, caret).options, option => option.value);

test('preserves the rest of the query when editing fields, operators and list values', () => {
    const field = 'name=="a and b" or updateStatusOld==PENDING';
    assert.ok(values(field, field.indexOf('Status')).includes('name=="a and b" or updateStatus==PENDING'));
    const operator = 'createdAt=gt=42 and name==gateway';
    assert.ok(values(operator, operator.indexOf('gt')).includes('createdAt=lt=42 and name==gateway'));
    const list = 'updateStatus=in=(PENDING,ERROR) and name==gateway';
    assert.ok(values(list, list.indexOf('ERROR')).includes('updateStatus=in=(PENDING,UNKNOWN) and name==gateway'));
});

test('labels logical suggestions and continues after textual and symbolic operators', () => {
    for (const prefix of ['name==x and ', 'name==x or ', 'name==x;', 'name==x,', 'name=="a and b" or ']) {
        assert.ok(values(prefix + 'upd').includes(prefix + 'updateStatus'));
    }
    assert.equal(suggest('name==x').options.find(option => option.label === 'and').description,
        'Both conditions must match');
    assert.ok(values('(name==x)').includes('(name==x) or '));
});

test('suggests values and operators appropriate to the field', () => {
    assert.ok(values('updateStatus==P').includes('updateStatus==PENDING'));
    assert.ok(values('updateStatus=in=(PENDING,E').includes('updateStatus=in=(PENDING,ERROR'));
    assert.ok(values('assignedDS.id=').includes('assignedDS.id=lt='));
    assert.ok(!values('updateStatus=').includes('updateStatus=lt='));
});

test('switches operator shapes without inserting invalid multi-value comparisons', () => {
    assert.ok(values('name==foo and group==west', 5).includes('name=in=(foo) and group==west'));
    assert.ok(values('name=in=(foo) or group==west', 5).includes('name==foo or group==west'));
    assert.ok(!values('name=in=(foo,bar)', 5).some(value => value.startsWith('name==')));
});

test('looks up unquoted names with spaces and preserves the following expression', () => {
    const query = 'name==North W and group==west';
    const result = suggest(query, query.indexOf(' and'));
    assert.equal(result.lookup.prefix, 'North W');
    assert.equal(result.lookup.option('North Wing').value, 'name=="North Wing" and group==west');
    assert.ok(values('name==foo an').includes('name==foo and '));
});

test('quotes values containing spaces, quotes, asterisks and backslashes', () => {
    const name = 'a "b"*' + String.fromCharCode(92) + 'c';
    const equality = suggest('name==ab').lookup.option(name).value;
    const membership = suggest('name=in=(ab').lookup.option(name).value;
    assert.equal(equality, 'name==' + JSON.stringify(name.replace('*', String.fromCharCode(92) + '*')));
    assert.equal(membership, 'name=in=(' + JSON.stringify(name));
    assert.equal(suggest('assignedDS.version=="1.').lookup.prefix, '1.');
    assert.equal(suggest('description==ab').lookup, null);
});

test('recognizes incomplete comparisons, groups, quotes and lists', () => {
    for (const text of ['name==', 'name=="x', 'name==x and ', '(name==x', 'updateStatus=in=(PENDING,']) {
        assert.equal(evaluate('scanFilter(' + JSON.stringify(text) + ').complete'), false, text);
    }
    assert.equal(evaluate('scanFilter("(name==x or updateStatus=in=(PENDING,ERROR))").complete'), true);
});
