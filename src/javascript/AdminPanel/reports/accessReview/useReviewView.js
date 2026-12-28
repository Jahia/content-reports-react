import {useCallback, useContext, useEffect, useRef, useState} from 'react';
import {saveAsFile} from '../reportClient';
import {fileNamePart} from './formats';
import {SiteContext} from './SiteContext';

export const PAGE_SIZE = 50;

const NOTHING = {page: null, offset: 0, error: null, isLoading: false, isLoaded: false, isExporting: false};

const viewOf = data => data?.admin?.contentReportsAccessReview?.view;

const lastOffset = total => Math.max(0, Math.ceil(total / PAGE_SIZE) - 1) * PAGE_SIZE;

/**
 * Loads the pages of one view, and exports all its lines.
 *
 * @param {Function} executeQuery
 * @param {string} query one of the view queries
 * @param {string} fileName the start of the name of the CSV file
 * @param {object|null} filters the variables of the query, or null when nothing is chosen
 */
export const useReviewView = ({executeQuery, query, fileName, filters}) => {
    const siteKey = useContext(SiteContext);
    const [state, setState] = useState(NOTHING);
    const lastRequest = useRef(0);
    const shownFilter = useRef(null);
    // The filters are a new object at each render: their text tells when they change
    const filterText = filters ? JSON.stringify(filters) : null;

    const load = useCallback(async (offset, refresh = false) => {
        lastRequest.current += 1;
        const request = lastRequest.current;
        // An answer that arrives after a newer request is dropped
        const update = change => request === lastRequest.current && setState(change);
        update(previous => ({...previous, error: null, isLoading: true}));
        try {
            const data = await executeQuery(query, {...JSON.parse(filterText), offset, limit: PAGE_SIZE, refresh, withCsv: false});
            const page = viewOf(data);
            if (offset > 0 && offset >= page?.total && request === lastRequest.current) {
                // The server read the data again, and this page no longer exists
                await load(lastOffset(page.total));
                return;
            }

            update(previous => ({...previous, page, offset, isLoading: false, isLoaded: true}));
        } catch (error) {
            // The lines that are shown stay, so that the buttons to try again stay too
            update(previous => ({...previous, error, isLoading: false}));
        }
    }, [executeQuery, query, filterText]);

    useEffect(() => {
        shownFilter.current = filterText;
        setState(NOTHING);
        if (filterText) {
            load(0);
        }

        return () => {
            lastRequest.current += 1;
            shownFilter.current = null;
        };
    }, [filterText, load]);

    const exportCsv = async () => {
        const update = change => shownFilter.current === filterText && setState(previous => ({...previous, ...change}));
        update({error: null, isExporting: true});
        try {
            const view = viewOf(await executeQuery(query, {...JSON.parse(filterText), offset: 0, limit: 1, refresh: false, withCsv: true}));
            // A file has no warning, so its name says that something is missing
            const suffix = view.gaps.complete ? '' : '-incomplete';
            const site = siteKey ? `site-${fileNamePart(siteKey)}-` : '';
            saveAsFile(view.csv, `access-review-${site}${fileName}-${view.readAt.slice(0, 10)}${suffix}.csv`);
            update({isExporting: false});
            if (view.readAt !== state.page.readAt && shownFilter.current === filterText) {
                // The file has newer data than the page
                await load(state.offset);
            }
        } catch (error) {
            update({error, isExporting: false});
        }
    };

    return {
        ...state,
        goTo: load,
        refresh: () => load(0, true),
        exportCsv
    };
};
