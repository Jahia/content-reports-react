import React, {useCallback, useEffect, useRef, useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_SETTINGS_QUERY} from '../../../graphql/accessReviewQueries';
import {postGraphql} from '../reportClient';
import UserView from './UserView';
import RoleView from './RoleView';
import TokenView from './TokenView';
import AccountView from './AccountView';
import ErrorMessage from './ErrorMessage';
import Glossary from './Glossary';
import {SiteContext} from './SiteContext';
import styles from './AccessReview.module.scss';

const TABS = ['user', 'role', 'tokens', 'accounts'];
const PANEL_ID = 'content-reports-access-review-panel';
const tabId = tab => `content-reports-access-review-tab-${tab}`;

// The tab that gets the focus with each key, from the position of the current one.
// Enter or Space opens it: each view asks the server for data
const KEYS = {
    ArrowRight: index => (index + 1) % TABS.length,
    ArrowLeft: index => (index + TABS.length - 1) % TABS.length,
    Home: () => 0,
    End: () => TABS.length - 1
};

const AccessReview = ({graphqlEndpoint, siteKey}) => {
    const {t} = useTranslation('contentReportReact');
    const [tab, setTab] = useState(TABS[0]);
    const [focusedTab, setFocusedTab] = useState(TABS[0]);
    const [settings, setSettings] = useState(null);
    const [error, setError] = useState(null);
    const tabButtons = useRef({});
    const executeQuery = useCallback((query, variables) => postGraphql(graphqlEndpoint, query, {...variables, siteKey}), [graphqlEndpoint, siteKey]);

    useEffect(() => {
        let isCurrent = true;
        executeQuery(ACCESS_REVIEW_SETTINGS_QUERY)
            .then(data => isCurrent && setSettings(data.admin.contentReportsAccessReview))
            .catch(err => isCurrent && setError(err));
        return () => {
            isCurrent = false;
        };
    }, [executeQuery]);

    const handleKeyDown = event => {
        const move = KEYS[event.key];
        if (move && !event.altKey && !event.ctrlKey && !event.metaKey) {
            event.preventDefault();
            const next = TABS[move(TABS.indexOf(focusedTab))];
            setFocusedTab(next);
            tabButtons.current[next].focus();
        }
    };

    const handleBlur = event => {
        if (!event.currentTarget.contains(event.relatedTarget)) {
            setFocusedTab(tab);
        }
    };

    const openTab = name => {
        setTab(name);
        setFocusedTab(name);
    };

    const isSite = siteKey !== null;

    return (
        <section className={styles.container} aria-labelledby="content-reports-access-review-title">
            <h2 id="content-reports-access-review-title" className={styles.title}>{isSite ? t('accessReview.siteTitle', {site: siteKey}) : t('accessReview.serverTitle')}</h2>
            <p className={styles.description}>{t(isSite ? 'accessReview.siteDescription' : 'accessReview.serverDescription')}</p>
            {error && <ErrorMessage error={error}/>}
            <p role="status">{!settings && !error && t('accessReview.loading')}</p>
            {settings && (
                <SiteContext.Provider value={siteKey}>
                    <div className={styles.tabs} role="tablist" aria-label={t('accessReview.tabsLabel')} onKeyDown={handleKeyDown} onBlur={handleBlur}>
                        {TABS.map(name => (
                            <button
                                key={name}
                                ref={button => {
                                    tabButtons.current[name] = button;
                                }}
                                type="button"
                                role="tab"
                                id={tabId(name)}
                                className={styles.tab}
                                aria-selected={name === tab}
                                aria-controls={PANEL_ID}
                                tabIndex={name === focusedTab ? 0 : -1}
                                onClick={() => openTab(name)}
                            >
                                {t(`accessReview.tabs.${name}`)}
                            </button>
                        ))}
                    </div>
                    <div role="tabpanel" id={PANEL_ID} className={styles.panel} aria-labelledby={tabId(tab)}>
                        <h3 className={styles.hidden}>{t(`accessReview.tabs.${tab}`)}</h3>
                        {tab === 'user' && <UserView executeQuery={executeQuery}/>}
                        {tab === 'role' && <RoleView executeQuery={executeQuery} roles={settings.roles}/>}
                        {tab === 'tokens' && <TokenView executeQuery={executeQuery} maxAgeDays={settings.tokenMaxAgeDays}/>}
                        {tab === 'accounts' && <AccountView executeQuery={executeQuery} unusedAfterDays={settings.unusedAfterDays}/>}
                    </div>
                    <Glossary/>
                </SiteContext.Provider>
            )}
        </section>
    );
};

AccessReview.propTypes = {
    graphqlEndpoint: PropTypes.string.isRequired,
    /** The site to review. Without it, the page shows the whole server */
    siteKey: PropTypes.string
};

AccessReview.defaultProps = {
    siteKey: null
};

export default AccessReview;
