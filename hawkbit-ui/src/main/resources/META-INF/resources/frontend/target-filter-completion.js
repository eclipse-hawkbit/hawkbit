/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
const fields = [
    'controllerId', 'name', 'description', 'updateStatus', 'ipAddress', 'lastControllerRequestAt',
    'createdAt', 'createdBy', 'lastModifiedAt', 'lastModifiedBy', 'assignedDS.id', 'assignedDS.name',
    'assignedDS.version', 'assignedDS.type', 'assignedDS.type.id', 'assignedDS.type.name', 'installedDS.id',
    'installedDS.name', 'installedDS.version', 'installedDS.type', 'installedDS.type.id', 'installedDS.type.name',
    'type.id', 'type.key', 'type.name', 'tag.id', 'tag.name', 'group', 'metadata.', 'attribute.'
];
const statuses = ['UNKNOWN', 'IN_SYNC', 'PENDING', 'ERROR', 'REGISTERED'];
const operators = [
    {symbol: '==', label: 'Equals', wildcard: true},
    {symbol: '!=', label: 'Does not equal', wildcard: true},
    {symbol: '=in=', label: 'One of these values', list: true},
    {symbol: '=out=', label: 'None of these values', list: true},
    {symbol: '=is=', label: 'Equals or is null', aliases: ['=eq='], wildcard: true, nullable: true},
    {symbol: '=not=', label: 'Does not equal or is not null', aliases: ['=ne='], wildcard: true, nullable: true},
    {symbol: '=lt=', label: 'Less than', aliases: ['<'], ordered: true},
    {symbol: '=le=', label: 'At most', aliases: ['<='], ordered: true},
    {symbol: '=gt=', label: 'Greater than', aliases: ['>'], ordered: true},
    {symbol: '=ge=', label: 'At least', aliases: ['>='], ordered: true}
];
const operatorBySymbol = new Map(operators.flatMap(operator =>
    [operator.symbol, ...(operator.aliases ?? [])].map(symbol => [symbol, operator])));
const operatorSymbols = [...operatorBySymbol.keys()].sort((a, b) => b.length - a.length);
const connectors = [['and', 'Both conditions must match'], ['or', 'Either condition can match']];
const scalarPattern = /^(?:"(?:\\[\s\S]|[^"\\])*(?:"|\\?$)|'(?:\\[\s\S]|[^'\\])*(?:'|\\?$)|[^\s"',;()=!<>]+)/;
const closedQuote = /^("(?:\\[\s\S]|[^"\\])*"|'(?:\\[\s\S]|[^'\\])*')$/;
// In completion mode only, a value that the user has not quoted yet may contain spaces.
const unquotedDraft = /^[^\s"',;()=!<>]+(?:\s+(?!(?:and|or)(?=\s|$|\())[^\s"',;()=!<>]+)*/i;
const numberFields = /(?:\.id|(?:created|modified|request)at)$/i;

// Record the spans to replace as well as the expected token at each boundary.
function scanFilter(query, lookupFields = new Set()) {
    const tokens = [];
    let state = 'field';
    let field = '', operator = '';
    let groups = 0, inList = false, i = 0;
    while (i < query.length) {
        const c = query[i];
        if (/\s/.test(c)) {
            i++;
            continue;
        }
        const start = i;
        const rest = query.slice(i);
        const add = (kind, text) => {
            i += text.length;
            tokens.push({kind, text, start, end: i, field, operator});
        };
        if (state === 'field') {
            if (c === '(') {
                groups++;
                i++;
                continue;
            }
            const name = rest.match(/^[^\s"',;()=!<>]+/)?.[0];
            if (!name) break;
            field = name.toLowerCase();
            operator = '';
            add('field', name);
            state = 'operator';
        } else if (state === 'operator') {
            operator = operatorSymbols.find(symbol => rest.startsWith(symbol)) ?? '';
            if (!operator) {
                add('operator', rest.match(/^[!=<>]\w*=?/)?.[0] ?? c);
                break;
            }
            add('operator', operator);
            state = operatorBySymbol.get(operator).list ? 'list' : 'value';
        } else if (state === 'list') {
            if (c !== '(') break;
            i++;
            inList = true;
            state = 'value';
        } else if (state === 'value') {
            const draft = lookupFields.has(field) ? rest.match(unquotedDraft)?.[0] : null;
            const value = draft ?? rest.match(scalarPattern)?.[0];
            if (!value) break;
            add('value', value);
            if (/^["']/.test(value) && !closedQuote.test(value)) break;
            state = inList ? 'listSeparator' : 'connector';
        } else if (state === 'listSeparator') {
            if (c === ',') state = 'value';
            else if (c === ')') {
                inList = false;
                state = 'connector';
            } else break;
            i++;
        } else if (c === ')' && groups > 0) {
            groups--;
            i++;
        } else {
            const connector = rest.match(/^(?:[;,]|(?:and|or)(?=\s|$|\())/i)?.[0];
            if (!connector) {
                const partial = rest.match(/^[ao]\w*/i)?.[0];
                if (partial) add('connector', partial);
                break;
            }
            add('connector', connector);
            state = 'field';
        }
    }
    const last = tokens.at(-1);
    const complete = !query.trim() || (i === query.length && state === 'connector' && groups === 0);
    return {tokens, field, operator, state, last, position: i, complete};
}

function quoteValue(value, operator) {
    // IN and ordered comparisons treat asterisks literally. Equality uses a second level of wildcard escaping.
    const literal = operator?.wildcard ? value.replaceAll('*', '\\*') : value;
    return '"' + literal.replace(/[\\"]/g, '\\$&') + '"';
}

function targetFilterSuggestions(query, caret = query.length, lookupFields = new Set()) {
    const scan = scanFilter(query.slice(0, caret), lookupFields);
    const full = caret === query.length ? scan : scanFilter(query, lookupFields);
    const match = full.tokens.find(token => caret >= token.start && caret < token.end);
    const last = scan.last?.end === caret ? scan.last : null;
    // At a complete operator or connector, the next keystroke starts the next token.
    const atTokenEnd = last && (last.kind === scan.state || last.kind === 'value'
        || last.kind === 'connector' && scan.state === 'connector');
    const token = match ?? (atTokenEnd ? last : null);
    const kind = token?.kind ?? scan.state;
    const prefix = token ? query.slice(token.start, caret) : '';
    const start = token?.start ?? caret;
    const end = token?.end ?? caret;
    const field = token?.field ?? scan.field;
    const operator = operatorBySymbol.get(token?.operator ?? scan.operator);
    const replace = (text, description, label = text, from = start, to = end) => ({
        label, description, value: query.slice(0, from) + text + query.slice(to), caret: from + text.length
    });
    const begins = (value, input) => value.toLowerCase().startsWith(input.toLowerCase());
    const fieldOptions = (fieldPrefix, from, to) => fields
        .filter(name => begins(name, fieldPrefix) && name !== fieldPrefix)
        .map(name => replace(name, 'Field', name, from, to));
    const options = [];
    let lookup = null;
    if (kind === 'field') {
        options.push(...fieldOptions(prefix, start, end));
        if (last?.kind === 'connector' && /^[a-z]/i.test(last.text)) {
            return {options: [], lookup};
        }
    } else if (kind === 'operator') {
        if (last?.kind === 'field' && !match) {
            options.push(...fieldOptions(last.text, last.start, last.end));
        }
        if (fields.some(name => name.toLowerCase() === field) || /^(metadata|attribute)\..+/.test(field)) {
            const argument = full.tokens[full.tokens.indexOf(token) + 1];
            for (const choice of operators) {
                if (choice.ordered && !numberFields.test(field) || !begins(choice.symbol, prefix)) continue;
                const {symbol, label} = choice;
                const suffix = query.slice(end);
                const hasList = /^\s*\(/.test(suffix);
                if (choice.list && !hasList) {
                    if (argument?.kind === 'value' && argument.start >= end && /^\s*$/.test(query.slice(end, argument.start))) {
                        options.push(replace(symbol + '(' + argument.text + ')', label, symbol, start, argument.end));
                    } else {
                        options.push(replace(symbol + '(', label, symbol));
                    }
                } else if (!choice.list && hasList) {
                    const closing = argument?.kind === 'value' && query.slice(argument.end).match(/^\s*\)/);
                    if (closing) {
                        options.push(replace(symbol + argument.text, label, symbol, start, argument.end + closing[0].length));
                    }
                } else {
                    options.push(replace(symbol, label, symbol));
                }
            }
        }
    } else if (kind === 'list') {
        options.push(replace('(', 'Start a list'));
    } else if (kind === 'value') {
        const raw = /^["']/.test(prefix) ? prefix.slice(1).replace(/\\(.)/gs, '$1') : prefix;
        const valuePrefix = operator?.wildcard ? raw.replaceAll('\\*', '*') : raw;
        if (field === 'updatestatus') {
            options.push(...statuses.filter(status => begins(status, valuePrefix))
                .map(status => replace(status, 'Update status')));
        }
        if (operator?.nullable && begins('null', valuePrefix)) {
            options.push(replace('null', 'Missing value'));
        }
        if (lookupFields.has(field) && valuePrefix.length >= 2 && !closedQuote.test(prefix)) {
            lookup = {
                field, prefix: valuePrefix,
                option: item => replace(quoteValue(item, operator), 'Existing value', item)
            };
        }
    }
    const partialConnector = kind === 'value' && !operator?.list && caret === query.length && !/^["']/.test(prefix)
        ? prefix.match(/\s+(a|an|o)$/i)?.[1] : null;
    if (kind === 'connector' || partialConnector || (scan.state === 'connector' && caret === query.length && !match)) {
        const connectorPrefix = kind === 'connector' ? prefix : partialConnector ?? '';
        const from = kind === 'connector' ? start : caret - connectorPrefix.length;
        for (const [word, description] of connectors.filter(([word]) => begins(word, connectorPrefix))) {
            const before = query.slice(0, from);
            const space = before && !/\s$/.test(before) ? ' ' : '';
            options.push(replace(space + word + ' ', description, word, from, kind === 'connector' ? end : caret));
        }
    }
    return {options: options.filter(option => option.value !== query), lookup};
}

let completionId = 0;

window.hawkbitTargetFilterCompletion = (field, lookupFieldNames, suggestionLimit) => {
    const input = field.inputElement;
    if (!input || input.dataset.targetFilterCompletion) return;
    input.dataset.targetFilterCompletion = 'true';
    const lookupFields = new Set(lookupFieldNames);

    const popup = document.createElement('div');
    popup.className = 'target-filter-popup';
    popup.hidden = true;
    const list = document.createElement('div');
    list.id = 'target-filter-options-' + ++completionId;
    list.setAttribute('role', 'listbox');
    list.setAttribute('aria-label', 'Filter suggestions');
    const hint = document.createElement('div');
    hint.className = 'target-filter-hint';
    hint.setAttribute('role', 'status');
    popup.append(list, hint);

    const status = document.createElement('div');
    status.className = 'target-filter-status';
    status.id = list.id + '-status';
    status.setAttribute('role', 'status');
    const wrapper = field.parentElement;
    wrapper.append(popup, status);
    input.setAttribute('role', 'combobox');
    input.setAttribute('aria-autocomplete', 'list');
    input.setAttribute('aria-controls', list.id);
    input.setAttribute('aria-expanded', 'false');
    input.setAttribute('aria-errormessage', status.id);

    let options = [], active = -1;
    let lookupTimer, lookupVersion = 0;
    let previewTimer, previewVersion = 0;
    let lastInputValue = input.value;

    const setStatus = (message, invalid = false) => {
        status.textContent = message;
        status.toggleAttribute('data-invalid', invalid);
        field.invalid = invalid;
        input.setAttribute('aria-invalid', String(invalid));
    };
    const close = () => {
        clearTimeout(lookupTimer);
        lookupVersion++;
        popup.hidden = true;
        input.setAttribute('aria-expanded', 'false');
        input.removeAttribute('aria-activedescendant');
        active = -1;
    };
    const apply = async explicit => {
        clearTimeout(previewTimer);
        const value = input.value;
        const version = ++previewVersion;
        const current = () => version === previewVersion && input.value === value && field.isConnected;
        const scan = scanFilter(value);
        if (!explicit && !scan.complete && scan.position === value.length) {
            setStatus('Finish the expression to preview results.');
            return;
        }
        setStatus('Applying filter…');
        try {
            if (!current()) return;
            const error = await field.$server.applyFilter(value, explicit);
            if (!current()) return;
            if (error) {
                setStatus(error, true);
                return;
            }
            setStatus('Filter applied.');
        } catch {
            if (current()) setStatus('Could not apply the filter. Try again.', true);
        }
    };
    const onEdit = () => {
        previewVersion++;
        clearTimeout(previewTimer);
        setStatus('');
        lastInputValue = input.value;
        previewTimer = setTimeout(() => apply(false), 600);
        update();
    };
    const select = option => {
        // Use the native input event so Vaadin synchronizes the edited value before an immediate search.
        input.value = option.value;
        input.setSelectionRange(option.caret, option.caret);
        input.dispatchEvent(new Event('input', {bubbles: true, composed: true}));
    };
    const render = (items, message = '', keepHighlight = false) => {
        const highlighted = keepHighlight ? options[active]?.value : null;
        options = items;
        active = items.findIndex(option => option.value === highlighted);
        input.removeAttribute('aria-activedescendant');
        list.replaceChildren(...options.map((option, index) => {
            const row = document.createElement('div');
            row.id = list.id + '-' + index;
            row.setAttribute('role', 'option');
            row.setAttribute('aria-selected', String(index === active));
            const label = document.createElement('span');
            label.textContent = option.label;
            const description = document.createElement('small');
            description.textContent = option.description;
            row.append(label, description);
            row.addEventListener('mousedown', event => event.preventDefault());
            row.addEventListener('click', () => select(option));
            return row;
        }));
        if (active >= 0) {
            const row = list.children[active];
            input.setAttribute('aria-activedescendant', row.id);
            row.scrollIntoView({block: 'nearest'});
        }
        hint.textContent = message;
        popup.hidden = !options.length && !message;
        input.setAttribute('aria-expanded', String(!popup.hidden));
    };
    const update = () => {
        clearTimeout(lookupTimer);
        const version = ++lookupVersion;
        const value = input.value, caret = input.selectionStart;
        const {options: local, lookup} = targetFilterSuggestions(value, caret, lookupFields);
        render(local);
        if (!lookup) return;
        lookupTimer = setTimeout(async () => {
            try {
                const values = await field.$server.suggestValues(lookup.field, lookup.prefix);
                if (version !== lookupVersion || value !== input.value || caret !== input.selectionStart) return;
                const matches = values.map(lookup.option).filter(option => option.value !== value);
                const message = matches.length ? 'Up to ' + suggestionLimit + ' results. Type more to narrow the matches.' : '';
                render([...matches, ...local], message, true);
            } catch {
                // Local suggestions remain available.
            }
        }, 300);
    };
    field.applyTargetFilter = () => {
        close();
        apply(true);
    };
    input.addEventListener('input', onEdit);
    input.addEventListener('focus', update);
    input.addEventListener('click', update);
    input.addEventListener('blur', close);
    input.addEventListener('keydown', event => {
        if (event.isComposing || event.keyCode === 229) return;
        if (event.key === 'Enter' || event.key === 'Escape' && !popup.hidden) {
            event.preventDefault();
            event.stopImmediatePropagation();
            if (event.key === 'Escape') close();
            else if (active >= 0 && !popup.hidden) select(options[active]);
            else field.applyTargetFilter();
        } else if (event.key === 'Tab') {
            if (!popup.hidden && active >= 0) select(options[active]);
            close();
        } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
            if (popup.hidden) update();
            if (!options.length || popup.hidden) return;
            event.preventDefault();
            if (active >= 0) list.children[active].setAttribute('aria-selected', 'false');
            const step = event.key === 'ArrowDown' ? 1 : -1;
            active = (active < 0 && step < 0 ? options.length - 1 : (active + step + options.length) % options.length);
            const row = list.children[active];
            row.setAttribute('aria-selected', 'true');
            input.setAttribute('aria-activedescendant', row.id);
            row.scrollIntoView({block: 'nearest'});
        }
    }, true);
    input.addEventListener('keyup', event => {
        if (['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) update();
    });
    // Reset and selecting a saved filter update the field through Vaadin, without a native input event.
    field.addEventListener('value-changed', () => queueMicrotask(() => {
        if (input.value !== lastInputValue) {
            lastInputValue = input.value;
            close();
            previewVersion++;
            clearTimeout(previewTimer);
            setStatus('');
        }
    }));
};
